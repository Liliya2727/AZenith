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
import zx.azenith.ipc.IAZenithLineCallback;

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

    // Phase 2 system controls, connectivity, game launch, and touch macro RPCs (TX +22..+41)
    boolean setBrightness(float fraction);
    boolean setAutoBrightness(boolean enabled);
    boolean setVolume(int stream, int index);
    boolean setDnd(String mode);
    boolean setWifiEnabled(boolean enabled);
    String getWifiStateJson();
    boolean triggerWifiScan();
    boolean connectWifi(String ssid, boolean isSecured, int networkId);
    boolean setBluetoothEnabled(boolean enabled);
    boolean takeScreenshot(String outPath);
    boolean setColorScheme(boolean enabled, float r, float g, float b, float sat);
    boolean clearBackgroundApps();
    boolean prelaunchGame(String packageName);
    boolean setStatusBarDisabled(boolean disabled, int autoRestoreDelayMs);
    boolean startMacroRecord(String outPath, String statusPath, String stopPath);
    boolean stopMacroRecord(boolean cancel);
    boolean startMacroPlay(String filePath, float speed, boolean loopMode, String stopPath);
    boolean stopMacroPlay();
    boolean isMacroRunning(boolean isRecord);
    boolean deleteMacroFile(String path);

    // Phase 3A tweaks, thermalcore, fps sessions, and apk update RPCs (TX +42..+56)
    String getTweakCapabilitiesJson();
    boolean setGovernor(String gov);
    boolean setIoScheduler(String sched);
    boolean setMaliGovernor(String gov);
    boolean setRenderer(String renderer);
    boolean setThermalCore(boolean enabled);
    boolean setProfileNotifications(boolean enabled);
    String getThermalLiveSnapshot(int maxLines);
    String replayThermalLog();
    boolean exportThermalLog(String destPath);
    boolean resetThermalState(int target, boolean restartIfRunning);
    String listFpsSessionsJson();
    String readFpsSessionFile(String fileBase, boolean isCsv);
    boolean deleteFpsSession(String fileBase);
    String installUpdateApk();

    // Phase 3B diagnostics, wallpaper, bypass streaming, and sysfs read RPCs (TX +57..+63)
    boolean collectLogs(String targetPath, String deviceName, String chipsetName, String appVersion, boolean saveToDownloads);
    String getWallpaperSignature(String candidatesNewline);
    boolean copyWallpaperToCache(String sourcePath, String destPath);
    String runBypassRestore();
    String listBypassPaths();
    boolean runBypassCheck(String flagArg, String nodeArg, IAZenithLineCallback cb);
    String readSysfsFile(String path);

    // Phase 4A floating display helper, daemon lifecycle, and bluetooth dump RPCs (TX +64..+69)
    boolean registerFloatingDisplayBinder(IBinder binder);
    IBinder getFloatingDisplayBinder();
    boolean stopFloatingDisplay();
    boolean rerunDaemon();
    boolean uninstallModule();
    String getBluetoothManagerDump();
    boolean setGestureLock(boolean enabled);
}
