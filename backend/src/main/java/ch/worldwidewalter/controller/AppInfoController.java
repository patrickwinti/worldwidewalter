package ch.worldwidewalter.controller;

import ch.worldwidewalter.api.AppInfoControllerApi;
import ch.worldwidewalter.dto.VersionDto;
import ch.worldwidewalter.mapper.VersionMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller for information about the running application itself.
 *
 * <p>Implements {@link AppInfoControllerApi}, which is generated from {@code api/openapi.yaml}.
 * The version shown in the frontend footer comes from here rather than from the frontend build,
 * so it always names the backend build that is actually serving the page.
 **/
@RestController
@CrossOrigin({"http://localhost:4200", "http://worldwidewalter.ch", "https://worldwidewalter.ch", "https://www.worldwidewalter.ch"})
public class AppInfoController implements AppInfoControllerApi {

    private final ObjectProvider<BuildProperties> buildProperties;

    /**
     * {@link BuildProperties} only exists when the jar carries build information, so it is
     * looked up lazily instead of being required at startup.
     *
     * @param buildProperties provider of the build information, which may be empty
     */
    AppInfoController(ObjectProvider<BuildProperties> buildProperties) {
        this.buildProperties = buildProperties;
    }

    @Override
    public ResponseEntity<VersionDto> getVersion() {
        return ResponseEntity.ok(VersionMapper.toDto(buildProperties.getIfAvailable()));
    }
}
