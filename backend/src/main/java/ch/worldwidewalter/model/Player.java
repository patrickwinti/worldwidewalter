package ch.worldwidewalter.model;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;

/**
 * Model class with basic
 * information of the player.
 *
 * <p>A player has two identifiers: the public {@code id}, which every client of the game may see
 * (lobby, host marking, sphinx of a round), and the secret {@code token}, which only the player's
 * own client receives and which authenticates their requests. The token is left out of
 * {@code toString} so that logging a player never leaks it.
 *
 * <p>Two players are equal if their {@code id} is. Players are the keys of the sphinx candidates, so
 * nothing that changes while they play, such as {@code connected}, may be part of the hash code: a
 * map would no longer find a player who dropped out.
 */
@Data
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Player {
    @NotNull
    @EqualsAndHashCode.Include
    private String id;
    @NotNull
    @ToString.Exclude
    private String token;
    private String name;
    private boolean connected = true;
    @ToString.Exclude
    private Instant disconnectedSince;

    /**
     * @param id    public player id, safe to show to the other players
     * @param token secret token that authenticates the player's own requests
     * @param name  display name
     */
    public Player(String id, String token, String name) {
        this.id = id;
        this.token = token;
        this.name = name;
    }

    /**
     * Whether the given token is this player's secret token. Compared in constant time, so the
     * response time does not tell an attacker how much of a guessed token was right.
     *
     * @param candidate the token presented by a client, may be null
     * @return true if it is this player's token
     */
    public boolean hasToken(String candidate) {
        if (candidate == null || token == null) {
            return false;
        }
        return MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), candidate.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Marks the player as connected and clears any pending disconnect grace timer.
     */
    public void markConnected() {
        this.connected = true;
        this.disconnectedSince = null;
    }

    /**
     * Marks the player as disconnected. The grace timer is anchored at the first drop, so a
     * repeated disconnect event does not reset how long the player has already been gone.
     *
     * @param now the moment the disconnect was observed
     */
    public void markDisconnected(Instant now) {
        this.connected = false;
        if (this.disconnectedSince == null) {
            this.disconnectedSince = now;
        }
    }

    /**
     * Whether the player should still be counted as present. A connected player is always
     * present; a disconnected player is treated as present until the grace period elapses, so
     * that brief connection hiccups do not drop them from the game.
     *
     * @param now   the current time
     * @param grace how long a disconnected player is still treated as present
     * @return true if connected, or disconnected no longer than the grace period ago
     */
    public boolean isPresent(Instant now, Duration grace) {
        if (connected || disconnectedSince == null) {
            return true;
        }
        return Duration.between(disconnectedSince, now).compareTo(grace) <= 0;
    }
}
