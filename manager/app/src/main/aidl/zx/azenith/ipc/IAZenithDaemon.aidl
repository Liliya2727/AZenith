/*
 * Copyright (C) 2026-2027 Zexshia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package zx.azenith.ipc;

import zx.azenith.ipc.IAZenithCallback;

/**
 * Binder interface served by `archdaemon` (`azenith.daemon`).
 * Method declaration order MUST match `TX_*` codes in `archdaemon/src/binder_ipc.rs`.
 */
interface IAZenithDaemon {
    int getProtocolVersion();
    void registerCallback(IAZenithCallback cb);
    void unregisterCallback(IAZenithCallback cb);
    boolean setProfile(int mode);
    boolean setAutoMode(int mode);
    boolean sendRecordCmd(String cmd);
    boolean sendScreenRecCmd(String cmd);
    boolean reloadConfig();
    boolean reloadApplist();
    boolean setSessionBypass(int mode);

    // Phase 1 core bootstrap, config, applist, prop, and reboot RPCs (TX +10..+21)
    String getDaemonInfoJson();
    boolean ensureManagerPermissions();
    String readConfigJson();
    boolean setConfigValue(String key, String value);
    boolean setConfigManyJson(String updatesJson);
    String readApplistJson();
    boolean writeApplistJson(String json);
    boolean upsertApplistEntry(String packageName, String entryJson);
    boolean setProp(String key, String value);
    String getPendingRebootKeys();
    boolean setPendingRebootKeys(String keysNewline);
    boolean reboot(int mode);
}
