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

package com.android.server.pm;

import android.Manifest;
import android.annotation.NonNull;
import android.annotation.Nullable;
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
 * Tracks per-user packages with Limited Contact Access enabled and spoofs
 * Contacts permissions to the calling app itself while real permissions remain revoked.
 */
public final class LimitedContactAccessState {
    private static final String TAG = "LimitedContactAccess";

    public static final String SETTING_LIMITED_CONTACT_PACKAGES =
            "limited_contact_access_packages";

    private static final Object sLock = new Object();

    @GuardedBy("sLock")
    private static final ArrayMap<Integer, ArraySet<String>> sEnabledPackagesByUser =
            new ArrayMap<>();

    private static volatile Context sContext;

    private LimitedContactAccessState() {}

    public static void init(@NonNull Context context, @NonNull Handler handler) {
        sContext = context;
        final ContentResolver cr = context.getContentResolver();
        final Uri uri = Settings.Secure.getUriFor(SETTING_LIMITED_CONTACT_PACKAGES);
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
            final ArraySet<String> pkgs = sEnabledPackagesByUser.get(userId);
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
                    context.getContentResolver(), SETTING_LIMITED_CONTACT_PACKAGES, userId);
            if (!TextUtils.isEmpty(raw)) {
                for (String pkg : raw.split(":")) {
                    if (!TextUtils.isEmpty(pkg)) {
                        result.add(pkg);
                    }
                }
            }
        } catch (Exception e) {
            Slog.w(TAG, "Failed to read limited contact access packages for user " + userId, e);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
        return result;
    }

    public static boolean isSpoofedContactPermission(@NonNull String permissionName) {
        switch (permissionName) {
            case Manifest.permission.READ_CONTACTS:
            case Manifest.permission.WRITE_CONTACTS:
            case Manifest.permission.GET_ACCOUNTS:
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
        if (callingUid != targetUid || !isSpoofedContactPermission(permissionName)) {
            return false;
        }
        if (!isEnabled(userId, packageName)) {
            return false;
        }
        return requestedPermissions == null || requestedPermissions.contains(permissionName);
    }
}
