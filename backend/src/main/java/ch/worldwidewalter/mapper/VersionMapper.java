package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.VersionDto;
import org.springframework.boot.info.BuildProperties;

/**
 * Maps the build information Spring Boot reads from {@code META-INF/build-info.properties}
 * onto the version of the API contract.
 */
public final class VersionMapper {

    /** Shown when the jar was built without build information, e.g. straight from the IDE. */
    static final String UNKNOWN = "unknown";

    private VersionMapper() {
    }

    /**
     * Builds the version of the running application.
     *
     * <p>{@code buildProperties} is {@code null} when the build-info goal of the
     * spring-boot-maven-plugin did not run (an IDE start, for example). The endpoint still answers
     * then, with "unknown", because the footer that shows the version must never break the page.
     *
     * @param buildProperties build information, or {@code null} if there is none
     * @return version and short git revision of the build
     */
    public static VersionDto toDto(BuildProperties buildProperties) {
        if (buildProperties == null) {
            return new VersionDto(UNKNOWN, UNKNOWN);
        }
        String revision = buildProperties.get("revision");
        return new VersionDto(
                orUnknown(buildProperties.getVersion()),
                orUnknown(revision));
    }

    private static String orUnknown(String value) {
        return value == null || value.isBlank() ? UNKNOWN : value;
    }
}
