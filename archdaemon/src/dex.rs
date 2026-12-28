// Copyright (C) 2026 Zexshia
//
// This program is free software: you can redistribute it and/or modify
// it under the terms of the GNU General Public License as published by
// the Free Software Foundation, version 3.
//
// This program is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty of
// MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
// GNU General Public License for more details.
//
// You should have received a copy of the GNU General Public License
// along with this program.  If not, see <https://www.gnu.org/licenses/>.
//
// ---------------- native VDEX / DEX static-int resolver ----------------
//
// Resolves `static final int TRANSACTION_*` fields directly from the device's
// `/system/framework/boot-framework.vdex` (Android 10-11 embedded DEX/CDEX)
// and `/system/framework/framework.jar` (Android 12+ Stored DEX entries) via
// read-only `mmap` — zero external crates, zero `app_process` / JVM forks.

use crate::{log_debug, log_warn};
use std::collections::HashMap;
use std::fs::File;
use std::os::fd::AsRawFd;
use std::path::Path;
use std::ptr::null_mut;


const VDEX_PATHS: &[&str] = &[
    "/system/framework/boot-framework.vdex",
    "/system/framework/arm64/boot-framework.vdex",
    "/system/framework/arm/boot-framework.vdex",
    "/data/misc/apexdata/com.android.art/dalvik-cache/boot-framework.vdex",
];
const FRAMEWORK_JAR_PATH: &str = "/system/framework/framework.jar";
const MAX_DEFLATE_DEX_BYTES: usize = 64 * 1024 * 1024;

/// Read-only memory-mapped file view; unmaps automatically on drop.
struct MmapFile {
    ptr: *mut libc::c_void,
    len: usize,
}

impl MmapFile {
    fn open(path: &Path) -> Option<Self> {
        let file = File::open(path).ok()?;
        let len = file.metadata().ok()?.len() as usize;
        if len == 0 {
            return None;
        }
        let ptr = unsafe {
            libc::mmap(
                null_mut(),
                len,
                libc::PROT_READ,
                libc::MAP_PRIVATE,
                file.as_raw_fd(),
                0,
            )
        };
        if ptr == libc::MAP_FAILED {
            return None;
        }
        Some(Self { ptr, len })
    }

    fn as_slice(&self) -> &[u8] {
        unsafe { std::slice::from_raw_parts(self.ptr as *const u8, self.len) }
    }
}

impl Drop for MmapFile {
    fn drop(&mut self) {
        unsafe {
            libc::munmap(self.ptr, self.len);
        }
    }
}

#[inline]
fn u16_le(b: &[u8], off: usize) -> Option<u16> {
    let s = b.get(off..off + 2)?;
    Some(u16::from_le_bytes([s[0], s[1]]))
}

#[inline]
fn u32_le(b: &[u8], off: usize) -> Option<u32> {
    let s = b.get(off..off + 4)?;
    Some(u32::from_le_bytes([s[0], s[1], s[2], s[3]]))
}

fn read_uleb128(b: &[u8], pos: &mut usize) -> Option<u32> {
    let mut result: u32 = 0;
    let mut shift: u32 = 0;
    for _ in 0..5 {
        let byte = *b.get(*pos)?;
        *pos += 1;
        result |= u32::from(byte & 0x7f) << shift;
        if (byte & 0x80) == 0 {
            return Some(result);
        }
        shift += 7;
    }
    None
}

fn read_signed_int(b: &[u8], pos: &mut usize, size: usize) -> Option<i32> {
    if size == 0 || size > 4 {
        return None;
    }
    let slice = b.get(*pos..*pos + size)?;
    *pos += size;
    let mut val: u32 = 0;
    for (i, &byte) in slice.iter().enumerate() {
        val |= u32::from(byte) << (i * 8);
    }
    let shift = (4 - size) * 8;
    Some(((val << shift) as i32) >> shift)
}

/// Parses one DEX `encoded_value`, returning `Some(Some(i32))` for integer values,
/// `Some(None)` for valid non-integer values, or `None` on malformed input.
fn skip_or_read_encoded_value(b: &[u8], pos: &mut usize) -> Option<Option<i32>> {
    let header = *b.get(*pos)?;
    *pos += 1;
    let vtype = header & 0x1f;
    let varg = usize::from(header >> 5);

    match vtype {
        // VALUE_BYTE (0x00): 1 signed byte
        0x00 => {
            let v = *b.get(*pos)? as i8;
            *pos += 1;
            Some(Some(i32::from(v)))
        }
        // VALUE_SHORT (0x02), VALUE_INT (0x04)
        0x02 | 0x04 => {
            let v = read_signed_int(b, pos, varg + 1)?;
            Some(Some(v))
        }
        // VALUE_CHAR..VALUE_ENUM fixed-length payloads (size = value_arg + 1)
        0x03 | 0x06 | 0x10 | 0x11 | 0x15..=0x1b => {
            let size = varg + 1;
            b.get(*pos..*pos + size)?;
            *pos += size;
            Some(None)
        }
        // VALUE_ARRAY (0x1c)
        0x1c => {
            let count = read_uleb128(b, pos)?;
            for _ in 0..count {
                skip_or_read_encoded_value(b, pos)?;
            }
            Some(None)
        }
        // VALUE_ANNOTATION (0x1d)
        0x1d => {
            let _type_idx = read_uleb128(b, pos)?;
            let count = read_uleb128(b, pos)?;
            for _ in 0..count {
                let _name_idx = read_uleb128(b, pos)?;
                skip_or_read_encoded_value(b, pos)?;
            }
            Some(None)
        }
        // VALUE_NULL (0x1e), VALUE_BOOLEAN (0x1f): 0 payload bytes
        0x1e | 0x1f => Some(None),
        _ => None,
    }
}

struct DexView<'a> {
    data: &'a [u8],
    data_base: usize,
    string_ids_size: u32,
    string_ids_off: usize,
    type_ids_size: u32,
    type_ids_off: usize,
    field_ids_size: u32,
    field_ids_off: usize,
    class_defs_size: u32,
    class_defs_off: usize,
}

impl<'a> DexView<'a> {
    fn parse(buf: &'a [u8]) -> Option<Self> {
        Self::parse_in_container(buf, 0)
    }

    /// Parses a DEX/CDEX header at `header_off` inside `container`.
    /// For DEX v041 multi-DEX containers, offsets inside each sub-DEX header
    /// are relative to the start of `container` (offset 0), not `header_off`.
    fn parse_in_container(container: &'a [u8], header_off: usize) -> Option<Self> {
        let hdr = container.get(header_off..)?;
        if hdr.len() < 0x70 {
            return None;
        }
        let is_dex = &hdr[0..4] == b"dex\n";
        let is_cdex = &hdr[0..4] == b"cdex";
        if !is_dex && !is_cdex {
            return None;
        }
        if u32_le(hdr, 0x28)? != 0x1234_5678 {
            return None;
        }
        let file_size = u32_le(hdr, 0x20)? as usize;
        let header_size = u32_le(hdr, 0x24)? as usize;
        let is_v041_container = is_dex && &hdr[4..7] == b"041" && header_size >= 0x78 && hdr.len() >= 0x78;
        let data = if is_v041_container {
            let container_size = u32_le(hdr, 0x70)? as usize;
            container.get(0..container_size).unwrap_or(container)
        } else {
            hdr.get(0..file_size).unwrap_or(hdr)
        };
        let data_base = if is_cdex && data.len() >= 0x7c {
            u32_le(data, 0x6c)? as usize
        } else {
            0
        };

        Some(Self {
            data,
            data_base,
            string_ids_size: u32_le(hdr, 0x38)?,
            string_ids_off: u32_le(hdr, 0x3c)? as usize,
            type_ids_size: u32_le(hdr, 0x40)?,
            type_ids_off: u32_le(hdr, 0x44)? as usize,
            field_ids_size: u32_le(hdr, 0x50)?,
            field_ids_off: u32_le(hdr, 0x54)? as usize,
            class_defs_size: u32_le(hdr, 0x60)?,
            class_defs_off: u32_le(hdr, 0x64)? as usize,
        })
    }

    fn string(&self, idx: u32) -> Option<&'a str> {
        if idx >= self.string_ids_size {
            return None;
        }
        let raw_off = u32_le(self.data, self.string_ids_off + (idx as usize) * 4)? as usize;
        let mut pos = self.data_base + raw_off;
        let _utf16_len = read_uleb128(self.data, &mut pos)?;
        let start = pos;
        while *self.data.get(pos)? != 0 {
            pos += 1;
        }
        std::str::from_utf8(&self.data[start..pos]).ok()
    }

    fn type_desc(&self, type_idx: u32) -> Option<&'a str> {
        if type_idx >= self.type_ids_size {
            return None;
        }
        let str_idx = u32_le(self.data, self.type_ids_off + (type_idx as usize) * 4)?;
        self.string(str_idx)
    }

    fn field_name(&self, field_idx: u32) -> Option<&'a str> {
        if field_idx >= self.field_ids_size {
            return None;
        }
        let name_idx = u32_le(self.data, self.field_ids_off + (field_idx as usize) * 8 + 4)?;
        self.string(name_idx)
    }

    fn resolve_into(
        &self,
        wanted_classes: &HashMap<String, Vec<(&'static str, &'static str)>>,
        found: &mut HashMap<&'static str, u32>,
    ) {
        for i in 0..self.class_defs_size as usize {
            let def_off = self.class_defs_off + i * 32;
            let Some(class_idx) = u32_le(self.data, def_off) else {
                break;
            };
            let Some(desc) = self.type_desc(class_idx) else {
                continue;
            };
            let Some(wanted_fields) = wanted_classes.get(desc) else {
                continue;
            };

            let Some(class_data_off) = u32_le(self.data, def_off + 24) else {
                continue;
            };
            let Some(static_values_off) = u32_le(self.data, def_off + 28) else {
                continue;
            };
            if class_data_off == 0 || static_values_off == 0 {
                continue;
            }

            let mut cpos = self.data_base + (class_data_off as usize);
            let Some(static_fields_size) = read_uleb128(self.data, &mut cpos) else {
                continue;
            };
            if read_uleb128(self.data, &mut cpos).is_none()
                || read_uleb128(self.data, &mut cpos).is_none()
                || read_uleb128(self.data, &mut cpos).is_none()
            {
                continue;
            }

            let mut static_field_indices = Vec::with_capacity(static_fields_size as usize);
            let mut acc: u32 = 0;
            for _ in 0..static_fields_size {
                let Some(diff) = read_uleb128(self.data, &mut cpos) else {
                    break;
                };
                if read_uleb128(self.data, &mut cpos).is_none() {
                    break;
                }
                acc = acc.wrapping_add(diff);
                static_field_indices.push(acc);
            }

            let mut vpos = self.data_base + (static_values_off as usize);
            let Some(val_count) = read_uleb128(self.data, &mut vpos) else {
                continue;
            };

            for idx in 0..(val_count as usize).min(static_field_indices.len()) {
                let Some(maybe_int) = skip_or_read_encoded_value(self.data, &mut vpos) else {
                    break;
                };
                let Some(val) = maybe_int else {
                    continue;
                };
                if val <= 0 {
                    continue;
                }
                let Some(fname) = self.field_name(static_field_indices[idx]) else {
                    continue;
                };
                for &(field, full_query) in wanted_fields {
                    if fname == field {
                        found.entry(full_query).or_insert(val as u32);
                    }
                }
            }
        }
    }
}

/// Converts `"android.app.IActivityManager.Stub::TRANSACTION_foo"` into
/// `("Landroid/app/IActivityManager$Stub;", "TRANSACTION_foo")`.
fn parse_query(q: &'static str) -> Option<(String, &'static str)> {
    let (class_dot, field) = q.split_once("::")?;
    let class_slash = if let Some(prefix) = class_dot.strip_suffix(".Stub") {
        format!("L{}$Stub;", prefix.replace('.', "/"))
    } else {
        format!("L{};", class_dot.replace('.', "/"))
    };
    Some((class_slash, field))
}

/// Scans a single DEX buffer or a DEX v041 multi-DEX container.
/// Returns the number of DEX headers parsed.
fn scan_dex_bytes(
    buf: &[u8],
    wanted: &HashMap<String, Vec<(&'static str, &'static str)>>,
    found: &mut HashMap<&'static str, u32>,
    total_queries: usize,
) -> usize {
    if buf.len() < 0x70 {
        return 0;
    }
    let is_v041 = &buf[0..7] == b"dex\n041" && u32_le(buf, 0x24).unwrap_or(0) >= 0x78;
    if !is_v041 {
        return if let Some(view) = DexView::parse(buf) {
            view.resolve_into(wanted, found);
            1
        } else {
            0
        };
    }

    let container_size = u32_le(buf, 0x70).unwrap_or(buf.len() as u32) as usize;
    let container = buf.get(0..container_size).unwrap_or(buf);
    let mut off = 0usize;
    let mut count = 0usize;
    while off + 0x70 <= container.len() && found.len() < total_queries {
        let Some(view) = DexView::parse_in_container(container, off) else {
            break;
        };
        view.resolve_into(wanted, found);
        count += 1;
        let file_size = u32_le(container, off + 0x20).unwrap_or(0) as usize;
        if file_size == 0 {
            break;
        }
        off = off.saturating_add(file_size);
    }
    count
}

fn scan_vdex(
    path: &Path,
    wanted: &HashMap<String, Vec<(&'static str, &'static str)>>,
    found: &mut HashMap<&'static str, u32>,
) {
    let Some(map) = MmapFile::open(path) else {
        log_debug!("dex", "vdex: {} not readable", path.display());
        return;
    };
    let buf = map.as_slice();
    if buf.len() < 8 || &buf[0..4] != b"vdex" {
        return;
    }
    let ver = std::str::from_utf8(&buf[4..8])
        .unwrap_or("????")
        .trim_end_matches('\0');

    let mut pos = 8usize;
    let mut dex_count = 0usize;
    while pos + 0x70 <= buf.len() {
        let is_dex = &buf[pos..pos + 4] == b"dex\n" && buf[pos + 7] == 0;
        let is_cdex = &buf[pos..pos + 4] == b"cdex" && buf[pos + 7] == 0;
        if (is_dex || is_cdex) && u32_le(buf, pos + 0x28) == Some(0x1234_5678) {
            if let Some(view) = DexView::parse(&buf[pos..]) {
                let step = view.data.len();
                view.resolve_into(wanted, found);
                dex_count += 1;
                pos += step.max(4);
                continue;
            }
        }
        pos += 4;
    }
    log_debug!("dex", "vdex: {} ver={ver} embedded_dex={dex_count}", path.display());
}

fn scan_jar(
    path: &Path,
    wanted: &HashMap<String, Vec<(&'static str, &'static str)>>,
    found: &mut HashMap<&'static str, u32>,
    total_queries: usize,
) {
    let Some(map) = MmapFile::open(path) else {
        log_warn!("dex", "dex: {} not readable", path.display());
        return;
    };
    let buf = map.as_slice();
    if buf.len() < 22 {
        return;
    }

    let search_start = buf.len().saturating_sub(65_557);
    let mut eocd = None;
    let mut p = buf.len() - 22;
    loop {
        if &buf[p..p + 4] == b"PK\x05\x06" {
            eocd = Some(p);
            break;
        }
        if p == search_start {
            break;
        }
        p -= 1;
    }
    let Some(eocd_off) = eocd else {
        log_warn!("dex", "dex: {} has no ZIP EOCD", path.display());
        return;
    };

    let cd_entries = u16_le(buf, eocd_off + 10).unwrap_or(0) as usize;
    let mut cd_off = u32_le(buf, eocd_off + 16).unwrap_or(0) as usize;
    let mut dex_scanned = 0usize;

    for _ in 0..cd_entries {
        if found.len() >= total_queries {
            break;
        }
        if cd_off + 46 > buf.len() || &buf[cd_off..cd_off + 4] != b"PK\x01\x02" {
            break;
        }
        let method = u16_le(buf, cd_off + 10).unwrap_or(0);
        let comp_size = u32_le(buf, cd_off + 20).unwrap_or(0) as usize;
        let name_len = u16_le(buf, cd_off + 28).unwrap_or(0) as usize;
        let extra_len = u16_le(buf, cd_off + 30).unwrap_or(0) as usize;
        let comment_len = u16_le(buf, cd_off + 32).unwrap_or(0) as usize;
        let lfh_off = u32_le(buf, cd_off + 42).unwrap_or(0) as usize;

        let name = std::str::from_utf8(buf.get(cd_off + 46..cd_off + 46 + name_len).unwrap_or(&[]))
            .unwrap_or("");
        cd_off += 46 + name_len + extra_len + comment_len;

        if !name.ends_with(".dex") || (method != 0 && method != 8) {
            continue;
        }
        if lfh_off + 30 > buf.len() || &buf[lfh_off..lfh_off + 4] != b"PK\x03\x04" {
            continue;
        }
        let lfh_name_len = u16_le(buf, lfh_off + 26).unwrap_or(0) as usize;
        let lfh_extra_len = u16_le(buf, lfh_off + 28).unwrap_or(0) as usize;
        let data_off = lfh_off + 30 + lfh_name_len + lfh_extra_len;
        let Some(raw_bytes) = buf.get(data_off..data_off + comp_size) else {
            continue;
        };
        if method == 0 {
            dex_scanned += scan_dex_bytes(raw_bytes, wanted, found, total_queries);
        } else if let Ok(inflated) =
            miniz_oxide::inflate::decompress_to_vec_with_limit(raw_bytes, MAX_DEFLATE_DEX_BYTES)
        {
            dex_scanned += scan_dex_bytes(&inflated, wanted, found, total_queries);
        }
    }
    log_debug!("dex", "dex: {} scanned {dex_scanned} dex entries (cd_entries={cd_entries})", path.display());
}

/// Resolves all requested `"pkg.Class.Stub::TRANSACTION_name"` queries natively
/// from `boot-framework.vdex` and `framework.jar`, returning `"<query> <code>\n"` lines.
pub(crate) fn resolve_queries(queries: &[&'static str]) -> String {
    let mut wanted: HashMap<String, Vec<(&'static str, &'static str)>> = HashMap::new();
    for &q in queries {
        if let Some((desc, field)) = parse_query(q) {
            wanted.entry(desc).or_default().push((field, q));
        }
    }

    let mut found: HashMap<&'static str, u32> = HashMap::new();
    for vdex in VDEX_PATHS {
        if found.len() >= queries.len() {
            break;
        }
        scan_vdex(Path::new(vdex), &wanted, &mut found);
    }
    if found.len() < queries.len() {
        scan_jar(Path::new(FRAMEWORK_JAR_PATH), &wanted, &mut found, queries.len());
    }

    let mut out = String::new();
    for &q in queries {
        if let Some(&code) = found.get(q) {
            out.push_str(&format!("{q} {code}\n"));
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn query_converts_stub_to_dex_descriptor() {
        let (desc, field) = parse_query(
            "android.app.IActivityManager.Stub::TRANSACTION_registerProcessObserver",
        )
        .unwrap();
        assert_eq!(desc, "Landroid/app/IActivityManager$Stub;");
        assert_eq!(field, "TRANSACTION_registerProcessObserver");
    }

    #[test]
    fn uleb128_and_signed_int_decode() {
        let mut p = 0;
        assert_eq!(read_uleb128(&[0x7f], &mut p), Some(127));
        p = 0;
        assert_eq!(read_uleb128(&[0x80, 0x01], &mut p), Some(128));
        p = 0;
        // VALUE_INT (0x04), 1 byte (varg=0), value = 123
        assert_eq!(skip_or_read_encoded_value(&[0x04, 123], &mut p), Some(Some(123)));
        p = 0;
        // VALUE_INT (0x04), 2 bytes (varg=1), value = 300 (0x012c)
        assert_eq!(
            skip_or_read_encoded_value(&[(1 << 5) | 0x04, 0x2c, 0x01], &mut p),
            Some(Some(300))
        );
    }
}
