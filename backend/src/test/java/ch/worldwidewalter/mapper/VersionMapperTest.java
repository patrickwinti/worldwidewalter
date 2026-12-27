package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.VersionDto;
import org.junit.jupiter.api.Test;
import org.springframework.boot.info.BuildProperties;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VersionMapperTest {

    private static BuildProperties buildProperties(String version, String revision) {
        Properties entries = new Properties();
        if (version != null) {
            entries.setProperty("version", version);
        }
        if (revision != null) {
            entries.setProperty("revision", revision);
        }
        return new BuildProperties(entries);
    }

    @Test
    void mapsVersionAndRevision() {
        VersionDto dto = VersionMapper.toDto(buildProperties("1.0.5", "abc1234"));

        assertEquals("1.0.5", dto.getVersion());
        assertEquals("abc1234", dto.getRevision());
    }

    @Test
    void withoutBuildInformationEverythingIsUnknown() {
        VersionDto dto = VersionMapper.toDto(null);

        assertEquals(VersionMapper.UNKNOWN, dto.getVersion());
        assertEquals(VersionMapper.UNKNOWN, dto.getRevision());
    }

    @Test
    void missingOrBlankValuesBecomeUnknown() {
        VersionDto dto = VersionMapper.toDto(buildProperties(" ", null));

        assertEquals(VersionMapper.UNKNOWN, dto.getVersion());
        assertEquals(VersionMapper.UNKNOWN, dto.getRevision());
    }
}
