package com.ezcoinflip.manager;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit and Statistical Test for SecureOutcomeService.
 * Validates HMAC-SHA-256 deterministic digest calculation, secret uniqueness,
 * and runs a 1,000,000 games simulation to check for 50/50 winner distribution.
 */
public class SecureOutcomeServiceTest {

    @Test
    public void testDeterministicHmac() {
        SecureOutcomeService service = new SecureOutcomeService();
        UUID gameId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID joiner = UUID.randomUUID();
        double amount = 100.0;
        long nonce = 42;

        CoinFlipRandomContext context = new CoinFlipRandomContext(gameId, owner, joiner, amount, nonce);
        
        // Generate outcome
        CoinFlipOutcome outcome1 = service.generateOutcome(context);
        
        byte[] secret = outcome1.secret();
        byte[] digest1 = outcome1.digest();
        byte[] gameContextBytes = context.toBytes();
        
        // Verify manual HMAC recalculation matches
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            javax.crypto.spec.SecretKeySpec keySpec = new javax.crypto.spec.SecretKeySpec(secret, "HmacSHA256");
            mac.init(keySpec);
            byte[] reCalculatedDigest = mac.doFinal(gameContextBytes);
            assertArrayEquals(digest1, reCalculatedDigest, "Digest must be deterministic for the same secret + context");
        } catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testOneMillionGamesDistribution() {
        SecureOutcomeService service = new SecureOutcomeService();
        int totalGames = 1_000_000;
        int ownerWins = 0;
        
        UUID owner = UUID.randomUUID();
        UUID joiner = UUID.randomUUID();
        
        // Sample subset to verify randomness/uniqueness of generated secrets
        int subsetSize = 10_000;
        Set<String> secretHexSet = new HashSet<>(subsetSize);

        long startTime = System.currentTimeMillis();

        for (int i = 0; i < totalGames; i++) {
            UUID gameId = UUID.randomUUID();
            double amount = 10.0 + (i % 1000);
            long nonce = service.getNextNonce();
            
            CoinFlipRandomContext context = new CoinFlipRandomContext(gameId, owner, joiner, amount, nonce);
            CoinFlipOutcome outcome = service.generateOutcome(context);
            
            if (outcome.winnerUUID().equals(owner)) {
                ownerWins++;
            }
            
            if (i < subsetSize) {
                // Convert secret to hex to check uniqueness
                StringBuilder hex = new StringBuilder();
                for (byte b : outcome.secret()) {
                    hex.append(String.format("%02x", b));
                }
                secretHexSet.add(hex.toString());
            }
        }

        long endTime = System.currentTimeMillis();
        double durationSeconds = (endTime - startTime) / 1000.0;
        
        double winRatePercent = (double) ownerWins / totalGames * 100.0;
        
        System.out.println("=== SECURE RANDOM OUTCOME STATISTICAL TEST ===");
        System.out.println("Total Simulated Games: " + totalGames);
        System.out.println("Owner Wins: " + ownerWins + " (" + String.format("%.4f", winRatePercent) + "%)");
        System.out.println("Joiner Wins: " + (totalGames - ownerWins) + " (" + String.format("%.4f", 100.0 - winRatePercent) + "%)");
        System.out.println("Execution Time: " + durationSeconds + " seconds (" + String.format("%.2f", totalGames / durationSeconds) + " games/sec)");
        System.out.println("Unique Secrets checked (sample size " + subsetSize + "): " + secretHexSet.size());
        System.out.println("==============================================");

        // Verification of 50/50 distribution (allowing a safe margin of +/- 0.5% for 1M games)
        assertTrue(winRatePercent >= 49.5 && winRatePercent <= 50.5, 
            "Distribution is skewed! Win rate was " + winRatePercent + "%");
            
        // Verification of secret uniqueness (should be no duplicates)
        assertEquals(subsetSize, secretHexSet.size(), "Duplicate secrets detected!");
    }
}
