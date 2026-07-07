package com.ezcoinflip.manager;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Service to generate secure, cryptographic game outcomes using HMAC-SHA-256
 * and per-game secrets.
 */
public class SecureOutcomeService {

    private static final String HMAC_SHA_256 = "HmacSHA256";
    private final SecureRandom secureRandom = new SecureRandom();
    private final AtomicLong nonceCounter = new AtomicLong(1);

    public long getNextNonce() {
        return nonceCounter.getAndIncrement();
    }

    /**
     * Generates a deterministic outcome from the given immutable context.
     * Uses HMAC-SHA-256 with a unique 256-bit secret.
     */
    public CoinFlipOutcome generateOutcome(CoinFlipRandomContext context) {
        // 1. Create a unique 256-bit (32 bytes) game secret using SecureRandom
        byte[] gameSecret = new byte[32];
        secureRandom.nextBytes(gameSecret);

        // 2. Serialize game context deterministically
        byte[] gameContext = context.toBytes();

        // 3. Compute HMAC-SHA-256
        byte[] digest;
        try {
            Mac mac = Mac.getInstance(HMAC_SHA_256);
            SecretKeySpec keySpec = new SecretKeySpec(gameSecret, HMAC_SHA_256);
            mac.init(keySpec);
            digest = mac.doFinal(gameContext);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new RuntimeException("Failed to initialize HMAC-SHA-256", e);
        }

        // 4. Extract 1 bit from the digest
        int winnerBit = digest[0] & 1;

        // 5. Mapping: 0 = OWNER wins, 1 = JOINER wins
        boolean ownerWins = (winnerBit == 0);

        UUID winnerUUID = ownerWins ? context.getOwnerUUID() : context.getJoinerUUID();
        UUID loserUUID  = ownerWins ? context.getJoinerUUID() : context.getOwnerUUID();

        return new CoinFlipOutcome(winnerUUID, loserUUID, gameSecret, digest);
    }
}
