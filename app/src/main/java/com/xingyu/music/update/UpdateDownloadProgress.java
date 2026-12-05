package com.xingyu.music.update;

final class UpdateDownloadProgress {
    static final int COMPLETE = 1000;

    private UpdateDownloadProgress() {}

    static int inTenths(long received, long total) {
        if (total <= 0 || received <= 0) return 0;
        if (received >= total) return COMPLETE;
        return (int) (received * COMPLETE / total);
    }

    static String label(int tenths) {
        return (tenths / 10) + "." + (tenths % 10) + "%";
    }
}
