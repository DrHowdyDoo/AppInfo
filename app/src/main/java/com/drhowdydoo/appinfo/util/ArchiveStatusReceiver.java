package com.drhowdydoo.appinfo.util;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.util.Log;
import android.widget.Toast;

import androidx.core.content.IntentCompat;

public class ArchiveStatusReceiver extends BroadcastReceiver {

    private static final String TAG = "ArchiveStatusReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;

        int status = intent.getIntExtra(
                PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE
        );

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmIntent = IntentCompat.getParcelableExtra(
                    intent, Intent.EXTRA_INTENT, Intent.class
            );
            if (confirmIntent != null) {
                // Strip URI grant flags and allow only system PackageInstaller activities
                confirmIntent.removeFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                );
                ResolveInfo resolved = context.getPackageManager()
                        .resolveActivity(confirmIntent, PackageManager.MATCH_SYSTEM_ONLY);
                if (resolved != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(confirmIntent);
                }
            }
            return;
        }

        if (status == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(context, "App archived", Toast.LENGTH_SHORT).show();
        } else if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Log.e(TAG, "Archive failed (" + status + "): " + msg);
            Toast.makeText(context, "Couldn't archive app", Toast.LENGTH_SHORT).show();
        }
    }
}