package com.winlator.core;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import androidx.preference.PreferenceManager;

import com.winlator.MainActivity;
import com.winlator.R;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.Executors;

/* Some game services ignore the manifest category and only trust the category hint set by the installer */
public class GameCategory extends BroadcastReceiver {
    private static final String ACTION_INSTALL_STATUS = "com.winlator.action.INSTALL_STATUS";
    private static final int REENTER_DELAY = 1000;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_INSTALL_STATUS.equals(intent.getAction())) {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirmIntent = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(confirmIntent);
            }
            else if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                AppUtils.showToast(context, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            }
        }
        else if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) apply(context);
    }

    public static boolean isOwnInstaller(Context context) {
        String packageName = context.getPackageName();
        PackageManager packageManager = context.getPackageManager();
        try {
            String installer = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ? packageManager.getInstallSourceInfo(packageName).getInstallingPackageName() : packageManager.getInstallerPackageName(packageName);
            return packageName.equals(installer);
        }
        catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static void apply(Context context) {
        if (isOwnInstaller(context)) context.getPackageManager().setApplicationCategoryHint(context.getPackageName(), ApplicationInfo.CATEGORY_GAME);
    }

    // game services only check the category again after another app was in the foreground
    public static void reenter(final Activity activity) {
        activity.moveTaskToBack(true);
        final Intent intent = new Intent(activity, activity.getClass()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        new Handler(Looper.getMainLooper()).postDelayed(() -> activity.startActivity(intent), REENTER_DELAY);
    }

    public static void reinstall(final MainActivity activity) {
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:"+activity.getPackageName()));
            activity.startActivityForResult(intent, MainActivity.MANAGE_UNKNOWN_APP_SOURCES_REQUEST_CODE);
            return;
        }

        activity.preloaderDialog.show(R.string.loading);
        Executors.newSingleThreadExecutor().execute(() -> {
            PackageInstaller packageInstaller = activity.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(activity.getPackageName());

            ApplicationInfo appInfo = activity.getApplicationInfo();
            String[] apkPaths = new String[]{appInfo.sourceDir};
            if (appInfo.splitSourceDirs != null) apkPaths = ArrayUtils.concat(apkPaths, appInfo.splitSourceDirs);

            try (PackageInstaller.Session session = packageInstaller.openSession(packageInstaller.createSession(params))) {
                for (String apkPath : apkPaths) {
                    File apkFile = new File(apkPath);
                    try (InputStream inStream = new FileInputStream(apkFile);
                         OutputStream outStream = session.openWrite(apkFile.getName(), 0, apkFile.length())) {
                        StreamUtils.copy(inStream, outStream);
                        session.fsync(outStream);
                    }
                }

                PreferenceManager.getDefaultSharedPreferences(activity).edit().putBoolean("game_category_pending", true).apply();
                Intent intent = new Intent(activity, GameCategory.class).setAction(ACTION_INSTALL_STATUS);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0);
                session.commit(PendingIntent.getBroadcast(activity, 0, intent, flags).getIntentSender());
            }
            catch (IOException e) {
                AppUtils.showToast(activity, e.getMessage());
            }
            activity.preloaderDialog.closeOnUiThread();
        });
    }
}
