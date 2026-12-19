/*
 * Copyright (C) 2026 Pelita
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

package com.android.server.storage;

import android.Manifest;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.AppOpsManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Binder;
import android.os.Handler;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.Slog;

import com.android.internal.annotations.GuardedBy;

import java.util.Collection;

/**
 * Tracks per-user packages that have Limited Storage Access enabled.
 *
 * <p>State is persisted via {@link Settings.Secure} under {@link #SETTING_LIMITED_STORAGE_PACKAGES}
 * as a colon-delimited list of package names per user, allowing both system services and
 * system-SDK modules (PermissionController, MediaProvider, Settings) to stay in sync.
 */
public final class LimitedStorageAccessState {
    private static final String TAG = "LimitedStorageAccess";

    public static final String SETTING_LIMITED_STORAGE_PACKAGES =
            "limited_storage_access_packages";

    private static final Object sLock = new Object();

    @GuardedBy("sLock")
    private static final ArrayMap<Integer, ArraySet<String>> sEnabledPackagesByUser =
            new ArrayMap<>();

    private static volatile Context sContext;

    private LimitedStorageAccessState() {}

    public static void init(@NonNull Context context, @NonNull Handler handler) {
        sContext = context;
        final ContentResolver cr = context.getContentResolver();
        final Uri uri = Settings.Secure.getUriFor(SETTING_LIMITED_STORAGE_PACKAGES);
        cr.registerContentObserver(
                uri,
                false,
                new ContentObserver(handler) {
                    @Override
                    public void onChange(boolean selfChange, @Nullable Uri changedUri, int flags) {
                        invalidateCache();
                    }
                },
                UserHandle.USER_ALL);
        invalidateCache();
    }

    public static void invalidateCache() {
        synchronized (sLock) {
            sEnabledPackagesByUser.clear();
        }
        PackageManager.invalidatePackageInfoCache();
    }

    public static boolean isEnabled(int userId, @Nullable String packageName) {
        if (TextUtils.isEmpty(packageName) || userId < 0) {
            return false;
        }
        final Context context = sContext;
        if (context == null) {
            return false;
        }
        synchronized (sLock) {
            ArraySet<String> pkgs = sEnabledPackagesByUser.get(userId);
            if (pkgs != null) {
                return pkgs.contains(packageName);
            }
        }
        final ArraySet<String> loaded = loadForUser(context, userId);
        synchronized (sLock) {
            sEnabledPackagesByUser.put(userId, loaded);
            return loaded.contains(packageName);
        }
    }

    private static ArraySet<String> loadForUser(@NonNull Context context, int userId) {
        final ArraySet<String> result = new ArraySet<>();
        final long token = Binder.clearCallingIdentity();
        try {
            final String raw = Settings.Secure.getStringForUser(
                    context.getContentResolver(), SETTING_LIMITED_STORAGE_PACKAGES, userId);
            if (!TextUtils.isEmpty(raw)) {
                final String[] parts = raw.split(":");
                for (String pkg : parts) {
                    if (!TextUtils.isEmpty(pkg)) {
                        result.add(pkg);
                    }
                }
            }
        } catch (Exception e) {
            Slog.w(TAG, "Failed to read limited storage access packages for user " + userId, e);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
        return result;
    }

    public static boolean isSpoofedStoragePermission(@NonNull String permissionName) {
        switch (permissionName) {
            case Manifest.permission.READ_EXTERNAL_STORAGE:
            case Manifest.permission.WRITE_EXTERNAL_STORAGE:
            case Manifest.permission.READ_MEDIA_IMAGES:
            case Manifest.permission.READ_MEDIA_VIDEO:
            case Manifest.permission.READ_MEDIA_AUDIO:
            case Manifest.permission.ACCESS_MEDIA_LOCATION:
            case Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED:
            case Manifest.permission.MANAGE_EXTERNAL_STORAGE:
                return true;
            default:
                return false;
        }
    }

    public static boolean shouldSpoofPermission(
            int callingUid,
            int targetUid,
            int userId,
            @Nullable String packageName,
            @NonNull String permissionName,
            @Nullable Collection<String> requestedPermissions) {
        if (callingUid != targetUid || !isSpoofedStoragePermission(permissionName)) {
            return false;
        }
        if (!isEnabled(userId, packageName)) {
            return false;
        }
        if (requestedPermissions == null) {
            return true;
        }
        if (requestedPermissions.contains(permissionName)) {
            return true;
        }
        if (Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED.equals(permissionName)) {
            return requestedPermissions.contains(Manifest.permission.READ_MEDIA_IMAGES)
                    || requestedPermissions.contains(Manifest.permission.READ_MEDIA_VIDEO);
        }
        return false;
    }

    public static boolean shouldSpoofAppOp(
            int callingUid,
            int targetUid,
            int userId,
            @Nullable String packageName,
            int opCode) {
        if (opCode != AppOpsManager.OP_MANAGE_EXTERNAL_STORAGE) {
            return false;
        }
        if (callingUid != targetUid) {
            return false;
        }
        return isEnabled(userId, packageName);
    }

    public static boolean shouldDenyLegacyStorageOp(
            int userId, @Nullable String packageName, int opCode) {
        if (opCode != AppOpsManager.OP_LEGACY_STORAGE) {
            return false;
        }
        return isEnabled(userId, packageName);
    }
}
