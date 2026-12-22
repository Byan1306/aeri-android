package dev.byan.aeri.compat;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import com.google.android.gms.auth.api.identity.AuthorizationClient;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.auth.api.identity.RevokeAccessRequest;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Task;
import java.util.Collections;

/**
 * Official Google user consent adapter, independent of Aeri's anonymous catalog.
 * A host app must register its package/signing certificate in Google Cloud and enable YouTube Data API.
 * The OAuth bearer is for the public YouTube Data API only; never pass it to InnerTube or media URLs.
 */
public final class GoogleAuthorization {
    public static final String YOUTUBE_READONLY = "https://www.googleapis.com/auth/youtube.readonly";
    private final AuthorizationClient client;
    public GoogleAuthorization(Activity activity) { client = Identity.getAuthorizationClient(activity); }

    /** If this returns a resolution, launch its PendingIntent through the host Activity. */
    public Task<AuthorizationResult> request() {
        return client.authorize(AuthorizationRequest.builder()
            .setRequestedScopes(Collections.singletonList(new Scope(YOUTUBE_READONLY))).build());
    }

    public PendingIntent resolution(AuthorizationResult result) {
        return result.hasResolution() ? result.getPendingIntent() : null;
    }

    /** Host calls this only after successful Activity result. */
    public AuthorizationResult complete(Intent data) throws com.google.android.gms.common.api.ApiException {
        return client.getAuthorizationResultFromIntent(data);
    }

    /** Keep the short-lived bearer in memory; no cookie acquisition, logging or disk storage. */
    public String accessToken(AuthorizationResult result) {
        if (result.hasResolution() || !result.getGrantedScopes().contains(YOUTUBE_READONLY)
                || result.getAccessToken() == null) {
            throw new IllegalStateException("YouTube account permission was not granted");
        }
        return result.getAccessToken();
    }

    public Task<Void> disconnect() {
        return client.revokeAccess(RevokeAccessRequest.builder()
            .setScopes(Collections.singletonList(new Scope(YOUTUBE_READONLY))).build());
    }
}
