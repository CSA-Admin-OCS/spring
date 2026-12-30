package com.open.spring.mvc.person;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.json.JSONObject;

/**
 * What Flask says after a person used a reset code a Teacher or Admin issued: this uid may set a new password, until
 * a time. The page passes it to POST /mvc/person/reset/staff.
 *
 *   statement = base64url(json) + "." + base64url(HMAC-SHA256(secret, "staff-reset-v1:" + base64url(json)))
 *   json      = {"by_admin": true or false, "exp": seconds, "id": once, "uid": uid}
 *
 * The secret is RESET_TOKEN_SECRET. The label keeps a signature made for another purpose from being accepted here.
 * Flask's side is model/reset_code.py.
 */
public record StaffResetStatement(String uid, boolean byAdmin, String id, long expiresAt) {

    private static final String LABEL = "staff-reset-v1:";

    /** The statement if it is signed with this secret, well formed and not past its end; otherwise empty. */
    public static Optional<StaffResetStatement> verify(String token, String secret, long nowEpochSeconds) {
        if (token == null || secret == null || secret.isBlank()) {
            return Optional.empty();
        }
        String[] parts = token.trim().split("\\.", -1);
        if (parts.length != 2 || parts[0].isEmpty() || parts[1].isEmpty()) {
            return Optional.empty();
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal((LABEL + parts[0]).getBytes(StandardCharsets.UTF_8));
            if (!MessageDigest.isEqual(expected, Base64.getUrlDecoder().decode(parts[1]))) {  // constant time
                return Optional.empty();
            }
            JSONObject json = new JSONObject(new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8));
            if (!(json.opt("uid") instanceof String uid) || uid.isBlank() || !(json.opt("by_admin") instanceof Boolean byAdmin)
                    || !(json.opt("id") instanceof String id) || id.isBlank() || !(json.opt("exp") instanceof Number exp)
                    || exp.longValue() <= nowEpochSeconds) {
                return Optional.empty();
            }
            return Optional.of(new StaffResetStatement(uid, byAdmin, id, exp.longValue()));
        } catch (Exception e) {  // bad base64, bad JSON: not a statement
            return Optional.empty();
        }
    }

    public static Optional<StaffResetStatement> verify(String token, String secret) {
        return verify(token, secret, Instant.now().getEpochSecond());
    }
}
