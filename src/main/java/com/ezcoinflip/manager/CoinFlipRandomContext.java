package com.ezcoinflip.manager;

import java.nio.ByteBuffer;
import java.util.UUID;

/**
 * Immutable context containing deterministic data of a single CoinFlip game.
 */
public final class CoinFlipRandomContext {
    private final UUID gameId;
    private final UUID ownerUUID;
    private final UUID joinerUUID;
    private final double betAmount;
    private final long gameNonce;

    public CoinFlipRandomContext(UUID gameId, UUID ownerUUID, UUID joinerUUID, double betAmount, long gameNonce) {
        this.gameId = gameId;
        this.ownerUUID = ownerUUID;
        this.joinerUUID = joinerUUID;
        this.betAmount = betAmount;
        this.gameNonce = gameNonce;
    }

    public UUID getGameId() {
        return gameId;
    }

    public UUID getOwnerUUID() {
        return ownerUUID;
    }

    public UUID getJoinerUUID() {
        return joinerUUID;
    }

    public double getBetAmount() {
        return betAmount;
    }

    public long getGameNonce() {
        return gameNonce;
    }

    /**
     * Serializes the game data deterministically to a fixed-size byte array (64 bytes).
     */
    public byte[] toBytes() {
        ByteBuffer buffer = ByteBuffer.allocate(64);
        buffer.putLong(gameId.getMostSignificantBits());
        buffer.putLong(gameId.getLeastSignificantBits());
        buffer.putLong(ownerUUID.getMostSignificantBits());
        buffer.putLong(ownerUUID.getLeastSignificantBits());
        buffer.putLong(joinerUUID.getMostSignificantBits());
        buffer.putLong(joinerUUID.getLeastSignificantBits());
        buffer.putDouble(betAmount);
        buffer.putLong(gameNonce);
        return buffer.array();
    }
}
