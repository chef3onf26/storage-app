package ma.storage.scan;

import android.app.Activity;
import android.app.AppOpsManager;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Process;
import android.os.storage.StorageManager;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

public class MainActivity extends Activity {
    private static final String[] NAMES = {"صور", "فيديوهات", "صوت", "ملفات APK", "ملفات مضغوطة", "وثائق", "أخرى"};
    private static final String[] EXT = {
        " jpg jpeg png gif webp heic bmp dng ", " mp4 mkv mov avi 3gp webm ",
        " mp3 m4a opus ogg wav aac flac amr ", " apk apks xapk ",
        " zip rar 7z tar gz obb ", " pdf doc docx xls xlsx ppt pptx txt "};

    private LinearLayout list;
    private boolean scanning;
    private final long[] sizes = new long[NAMES.length];
    private final int[] counts = new int[NAMES.length];
    private final PriorityQueue<File> biggest =
            new PriorityQueue<>((a, b) -> Long.compare(a.length(), b.length()));

    private static class App {
        String name, pkg;
        long total, cache;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        list.setPadding(40, 40, 40, 40);
        scroll.addView(list);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (scanning) return;
        list.removeAllViews();
        if (!Environment.isExternalStorageManager()) {
            button("1. عطي الإذن للملفات", () -> open(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION));
        } else if (!hasUsageAccess()) {
            button("2. فعّل «الوصول إلى بيانات الاستخدام» لهاد التطبيق",
                    () -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        } else {
            button("حلل الهاتف", this::scan);
        }
    }

    private void open(String action) {
        startActivity(new Intent(action, Uri.parse("package:" + getPackageName())));
    }

    private boolean hasUsageAccess() {
        AppOpsManager ops = getSystemService(AppOpsManager.class);
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(), getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    private void scan() {
        scanning = true;
        list.removeAllViews();
        text("جاري التحليل... تسنى شوية", 20);
        new Thread(() -> {
            for (int i = 0; i < NAMES.length; i++) { sizes[i] = 0; counts[i] = 0; }
            biggest.clear();
            walk(Environment.getExternalStorageDirectory());
            List<App> apps = apps();
            runOnUiThread(() -> show(apps));
        }).start();
    }

    private void walk(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) { walk(f); continue; }
            String name = f.getName().toLowerCase(java.util.Locale.ROOT);
            String ext = " " + name.substring(name.lastIndexOf('.') + 1) + " ";
            int type = NAMES.length - 1;
            for (int i = 0; i < EXT.length; i++) if (EXT[i].contains(ext)) { type = i; break; }
            sizes[type] += f.length();
            counts[type]++;
            biggest.add(f);
            if (biggest.size() > 30) biggest.poll();
        }
    }

    private List<App> apps() {
        List<App> result = new ArrayList<>();
        PackageManager pm = getPackageManager();
        StorageStatsManager stats = getSystemService(StorageStatsManager.class);
        for (ApplicationInfo info : pm.getInstalledApplications(0)) {
            try {
                StorageStats s = stats.queryStatsForPackage(info.storageUuid, info.packageName,
                        Process.myUserHandle());
                App a = new App();
                a.name = pm.getApplicationLabel(info).toString();
                a.pkg = info.packageName;
                a.total = s.getAppBytes() + s.getDataBytes();
                a.cache = s.getCacheBytes();
                result.add(a);
            } catch (Exception ignored) { }
        }
        result.sort((a, b) -> Long.compare(b.total, a.total));
        return result;
    }

    private void show(List<App> apps) {
        scanning = false;
        list.removeAllViews();
        button("عاود التحليل", this::scan);
        try {
            StorageStatsManager stats = getSystemService(StorageStatsManager.class);
            long total = stats.getTotalBytes(StorageManager.UUID_DEFAULT);
            long free = stats.getFreeBytes(StorageManager.UUID_DEFAULT);
            title("التخزين");
            text("المجموع: " + size(total) + "\nالمستعمل: " + size(total - free) + "\nالخاوي: " + size(free), 18);
        } catch (Exception e) {
            text("ما قدرتش نقرا مساحة التخزين", 16);
        }
        title("الملفات حسب النوع");
        for (int i = 0; i < NAMES.length; i++)
            text(NAMES[i] + ": " + size(sizes[i]) + " (" + counts[i] + ")", 18);

        title("أكبر 30 ملف");
        List<File> files = new ArrayList<>(biggest);
        files.sort((a, b) -> Long.compare(b.length(), a.length()));
        String root = Environment.getExternalStorageDirectory().getPath();
        for (File f : files) text(size(f.length()) + "\n" + f.getPath().replace(root, ""), 14);

        title("التطبيقات (ضغط باش تفتح الإعدادات)");
        for (App a : apps) {
            TextView t = text(a.name + ": " + size(a.total) + "\nالكاش: " + size(a.cache) + "\n" + a.pkg, 16);
            t.setOnClickListener(v -> startActivity(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg))));
        }
    }

    private String size(long bytes) {
        return Formatter.formatFileSize(this, bytes);
    }

    private TextView text(String value, int sp) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(sp);
        t.setPadding(0, 12, 0, 12);
        list.addView(t);
        return t;
    }

    private void title(String value) {
        text(value, 22).setPadding(0, 48, 0, 12);
    }

    private void button(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> action.run());
        list.addView(b);
    }
}
