package ch.worldwidewalter.utils;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.random.RandomGenerator;

@Component
public class RandomProviderImpl implements RandomProvider {
    private static final int ROOM_CODE_LENGTH = 4;

    /**
     * Uppercase letters only, excluding the vowels A/E/I/O/U so that random codes cannot
     * spell real (potentially offensive) words, and excluding the ambiguous I/O. The
     * remaining consonants are unambiguous when read aloud or typed.
     */
    private static final char[] ROOM_CODE_ALPHABET =
            "BCDFGHJKLMNPQRSTVWXYZ".toCharArray();

    /** 256 bits: far beyond guessing, even with every game's tokens as targets. */
    private static final int PLAYER_TOKEN_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();
    private final RandomGenerator random = secureRandom;

    @Override
    public int getRandomIndex(int bound) {
        return random.nextInt(bound);
    }

    @Override
    public String getRoomCode() {
        StringBuilder code = new StringBuilder(ROOM_CODE_LENGTH);
        for (int i = 0; i < ROOM_CODE_LENGTH; i++) {
            code.append(ROOM_CODE_ALPHABET[random.nextInt(ROOM_CODE_ALPHABET.length)]);
        }
        return code.toString();
    }

    @Override
    public String getPlayerToken() {
        byte[] bytes = new byte[PLAYER_TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

}