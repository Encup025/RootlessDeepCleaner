package com.cleaner.deep;

import com.cleaner.deep.model.ScanItem;

interface ICleanerService {
    void destroy() = 16777114;

    List<ScanItem> scanAllJunk(in List<String> installedPackages, in List<String> whitelistPaths);
    long deleteSelectedItems(in List<ScanItem> selectedItems);

    boolean uninstallBloatwareForUser(String packageName);
    boolean disableAppForUser(String packageName);
    boolean restoreAppForUser(String packageName);
    boolean resetAppData(String packageName);

    void forceStopPackages(in List<String> packageNames);
    long cleanMlbbCacheAndLogs();
    boolean compileGameSpeedProfile(String packageName);
    String executeRawShell(String command);
}
