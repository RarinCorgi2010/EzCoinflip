package com.ezcoinflip.object;

import java.util.UUID;

/**
 * Represents a single active CoinFlip bet.
 */
public class CoinFlipBet {

    private final UUID ownerUUID;
    private final String ownerName;
    private final double amount;
    private final long createdAt;

    public CoinFlipBet(UUID ownerUUID, String ownerName, double amount) {
        this.ownerUUID = ownerUUID;
        this.ownerName = ownerName;
        this.amount = amount;
        this.createdAt = System.currentTimeMillis();
    }

    public UUID getOwnerUUID() { return ownerUUID; }
    public String getOwnerName() { return ownerName; }
    public double getAmount() { return amount; }
    public long getCreatedAt() { return createdAt; }
}
