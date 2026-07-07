package com.ezcoinflip.manager;

import java.util.UUID;

/**
 * Outcome of a CoinFlip game, holding the decided winner, loser,
 * and the cryptographic proof (secret and digest).
 */
public record CoinFlipOutcome(
    UUID winnerUUID,
    UUID loserUUID,
    byte[] secret,
    byte[] digest
) {}
