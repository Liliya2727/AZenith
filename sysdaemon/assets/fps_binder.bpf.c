/* SPDX-License-Identifier: GPL-3.0-only */
/*
 * Copyright (C) 2026 Zexshia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// Kernel side of the binder-tracepoint fps source. Records the focused
// app's per-frame SurfaceComposer transactions by filtering the
// binder_transaction tracepoint in-kernel: sender tgid in TARGETS,
// to_proc == CONFIG[0] (surfaceflinger), code == CONFIG[1] (the class that
// tracks the presented rate; the sibling per-vsync class doubles under the
// quick-settings shade), TF_ONE_WAY set.
// No userspace text is patched: this is a kernel tracepoint, so nothing in
// the sender process's memory changes.

#define SEC(NAME) __attribute__((section(NAME), used))

typedef unsigned long long u64;
typedef unsigned int u32;
typedef unsigned char u8;

#define __uint(name, val) int (*name)[val]

struct binder_record {
    u64 ktime_ns;
    u32 sender_tgid;
    u32 sender_tid;
    u32 code;
    u32 flags;
};

struct {
    __uint(type, 27); /* BPF_MAP_TYPE_RINGBUF */
    __uint(max_entries, 262144);
} RING_BUF SEC(".maps");

/* Set of sender tgids currently in scope (focused package's processes). */
struct {
    __uint(type, 1); /* BPF_MAP_TYPE_HASH */
    __uint(max_entries, 16);
    u32 *key;
    u8 *value;
} TARGETS SEC(".maps");

/* [0] = surfaceflinger tgid, [1] = frame-available transaction code. */
struct {
    __uint(type, 2); /* BPF_MAP_TYPE_ARRAY */
    __uint(max_entries, 4);
    u32 *key;
    u32 *value;
} CONFIG SEC(".maps");

/* Layout of the binder:binder_transaction tracepoint record (offsets from
 * /sys/kernel/tracing/events/binder/binder_transaction/format). */
struct binder_tp {
    unsigned short common_type;
    unsigned char common_flags;
    unsigned char common_preempt_count;
    int common_pid;
    int debug_id;
    int target_node;
    int to_proc;
    int to_thread;
    int reply;
    unsigned int code;
    unsigned int flags;
};

static u64 (*bpf_ktime_get_ns)(void) = (void *)5;
static u64 (*bpf_get_current_pid_tgid)(void) = (void *)14;
static void *(*bpf_map_lookup_elem)(void *map, const void *key) = (void *)1;
static void *(*bpf_ringbuf_reserve)(void *ringbuf, u64 size, u64 flags) = (void *)131;
static void (*bpf_ringbuf_submit)(void *data, u64 flags) = (void *)132;

#define TF_ONE_WAY 0x01

SEC("tracepoint/binder/binder_transaction")
int fps_binder(void *ctx)
{
    struct binder_tp *tp = (struct binder_tp *)ctx;

    if (!(tp->flags & TF_ONE_WAY))
        return 0;

    u64 pid_tgid = bpf_get_current_pid_tgid();
    u32 sender = (u32)(pid_tgid >> 32);
    u32 sender_tid = (u32)pid_tgid;
    if (sender == 0)
        return 0;

    u8 *allowed = bpf_map_lookup_elem(&TARGETS, &sender);
    if (!allowed || !*allowed)
        return 0;

    u32 zero = 0;
    u32 *sf_tgid = bpf_map_lookup_elem(&CONFIG, &zero);
    u32 one = 1;
    u32 *code_cfg = bpf_map_lookup_elem(&CONFIG, &one);
    if (!sf_tgid || !code_cfg || *sf_tgid == 0)
        return 0;
    if (tp->to_proc != (int)*sf_tgid || tp->code != *code_cfg)
        return 0;

    struct binder_record *record = bpf_ringbuf_reserve(&RING_BUF, sizeof(*record), 0);
    if (!record)
        return 0;

    record->ktime_ns = bpf_ktime_get_ns();
    record->sender_tgid = sender;
    record->sender_tid = sender_tid;
    record->code = tp->code;
    record->flags = tp->flags;
    bpf_ringbuf_submit(record, 0);
    return 0;
}

char _license[] SEC("license") = "GPL";
