package com.cleaner.deep;

import com.cleaner.deep.model.ScanItem;

interface ICleanerService {
    void destroy() = 16777114;

    List<ScanItem> scanAllJunk(in List<String> installedPackages, in List<String> whitelistPaths) = 2;
    long deleteSelectedItems(in List<ScanItem> selectedItems) = 3;

    boolean uninstallBloatwareForUser(String packageName) = 4;
    boolean disableAppForUser(String packageName) = 5;
    boolean restoreAppForUser(String packageName) = 6;
    boolean resetAppData(String packageName) = 7;

    void forceStopPackages(in List<String> packageNames) = 8;
    long cleanMlbbCacheAndLogs() = 9;
    boolean compileGameSpeedProfile(String packageName) = 10;
    String executeRawShell(String command) = 11;
}
