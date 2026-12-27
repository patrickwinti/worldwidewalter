package ch.worldwidewalter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Guards the two things that the compiler cannot check about the API contract.
 *
 * <p>{@code api/openapi.yaml} and the files it references are the single source of truth: the
 * backend generates {@code ch.worldwidewalter.dto} and {@code ch.worldwidewalter.api} from them, and the
 * frontend generates its models and HTTP services from them. Because the controllers implement
 * the generated interfaces, a controller that no longer matches the contract fails to compile.
 * What is left to check here is:
 * <ul>
 *   <li>{@code openapi.json} at the repo root &mdash; the single-file bundle of that tree,
 *       committed for Swagger UI and other tools &mdash; is still up to date;</li>
 *   <li>the application actually serves the operations the contract declares, and no others;</li>
 *   <li>the input length limit in the contract matches {@code MAX_INPUT_LENGTH} in the frontend.</li>
 * </ul>
 *
 * <p>Regenerate the bundle with:
 * <pre>cd backend &amp;&amp; mvn -Dopenapi.generate=true test -Dtest=OpenApiSpecTest</pre>
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@WebAppConfiguration
class OpenApiSpecTest {

    private static final String API_DOCS_PATH = "/api-docs";
    private static final String SPEC_FILE_NAME = "openapi.json";
    private static final String GENERATE_PROPERTY = "openapi.generate";
    /** Where the openapi-generator-maven-plugin resolves api/openapi.yaml into one file. */
    private static final String BUNDLE_PATH = "target/openapi-bundle/" + SPEC_FILE_NAME;
    private static final String FRONTEND_SETTINGS = "frontend/src/app/shared/settings.ts";
    private static final Pattern MAX_INPUT_LENGTH =
            Pattern.compile("export\\s+const\\s+MAX_INPUT_LENGTH\\s*=\\s*(\\d+)");

    @Autowired
    private MockMvc mvc;

    @Test
    void committedOpenApiBundleIsUpToDate() throws Exception {
        Path bundle = Path.of(BUNDLE_PATH).toAbsolutePath();
        assertTrue(Files.exists(bundle),
                "The bundle " + bundle + " is missing. It is produced during generate-sources, so run"
                        + " the test through Maven rather than on its own.");

        String generated = normalise(Files.readString(bundle, StandardCharsets.UTF_8));
        Path specFile = repoRoot().resolve(SPEC_FILE_NAME);

        if (Boolean.getBoolean(GENERATE_PROPERTY)) {
            Files.writeString(specFile, generated, StandardCharsets.UTF_8);
            return;
        }

        String committed = Files.exists(specFile)
                ? Files.readString(specFile, StandardCharsets.UTF_8)
                : "";
        assertEquals(generated, committed,
                "The committed " + specFile + " no longer matches api/openapi.yaml. Regenerate it with:\n"
                        + "  cd backend && mvn -Dopenapi.generate=true test -Dtest=OpenApiSpecTest\n"
                        + "and commit the result.");
    }

    /**
     * The contract is only worth anything if the application serves it. Signatures and payload
     * types are already pinned by the generated interfaces the controllers implement; this
     * catches an endpoint that exists on only one of the two sides.
     */
    @Test
    void applicationServesExactlyTheContractsOperations() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        var contract = operations(mapper.readTree(Files.readString(
                Path.of(BUNDLE_PATH).toAbsolutePath(), StandardCharsets.UTF_8)));
        var served = operations(mapper.readTree(fetchSpec()));

        assertEquals(contract, served,
                "The operations the application serves have drifted from api/openapi.yaml.");
    }

    /**
     * The 42-character input limit exists twice: as {@code maxLength} in the contract, which the
     * backend enforces through Bean Validation on the generated DTOs, and as
     * {@code MAX_INPUT_LENGTH} in the frontend, which sizes the input fields. The generated
     * TypeScript client carries no constraints, so nothing else notices when the two disagree
     * and players start getting 400s for text the UI let them type.
     */
    @Test
    void inputLimitsMatchTheFrontend() throws Exception {
        Path settings = repoRoot().resolve(FRONTEND_SETTINGS);
        Matcher matcher = MAX_INPUT_LENGTH.matcher(Files.readString(settings, StandardCharsets.UTF_8));
        assertTrue(matcher.find(), "MAX_INPUT_LENGTH not found in " + settings);
        int frontendLimit = Integer.parseInt(matcher.group(1));

        JsonNode schemas = new ObjectMapper()
                .readTree(Files.readString(Path.of(BUNDLE_PATH).toAbsolutePath(), StandardCharsets.UTF_8))
                .path("components").path("schemas");
        Map<String, JsonNode> limits = Map.of(
                "PlayerJoinRequestDto.playerName",
                schemas.path("PlayerJoinRequestDto").path("properties").path("playerName").path("maxLength"),
                "PropositionSubmissionDto.gaps[]",
                schemas.path("PropositionSubmissionDto").path("properties").path("gaps").path("items").path("maxLength"));
        limits.forEach((field, maxLength) -> assertEquals(frontendLimit, maxLength.asInt(-1),
                field + " maxLength in api/ must equal MAX_INPUT_LENGTH in " + FRONTEND_SETTINGS));
    }

    /** "POST /api/games" for every operation of an OpenAPI document, sorted. */
    private static TreeSet<String> operations(JsonNode document) {
        TreeSet<String> operations = new TreeSet<>();
        JsonNode paths = document.path("paths");
        for (Iterator<Map.Entry<String, JsonNode>> it = paths.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> path = it.next();
            path.getValue().fieldNames().forEachRemaining(method ->
                    operations.add(method.toUpperCase() + " " + path.getKey()));
        }
        return operations;
    }

    private String fetchSpec() throws Exception {
        return mvc.perform(get(API_DOCS_PATH).accept("application/json"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    /**
     * Re-serialises the bundle with recursively sorted keys and a trailing newline so the
     * committed file has a stable, diff-friendly representation, and restores OpenAPI 3.1
     * nullability, which the bundler writes in the 3.0 spelling the document's own version no
     * longer allows.
     */
    private static String normalise(String json) throws Exception {
        ObjectMapper mapper = new ObjectMapper()
                .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
        JsonNode tree = mapper.readTree(json);
        rewriteNullable(tree);
        Object sorted = mapper.treeToValue(tree, Object.class);
        return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(sorted) + "\n";
    }

    /** {@code {"type": "string", "nullable": true}} to {@code {"type": ["string", "null"]}}. */
    private static void rewriteNullable(JsonNode node) {
        if (node instanceof ArrayNode array) {
            array.forEach(OpenApiSpecTest::rewriteNullable);
            return;
        }
        if (!(node instanceof ObjectNode object)) {
            return;
        }
        object.forEach(OpenApiSpecTest::rewriteNullable);
        if (object.path("nullable").asBoolean() && object.path("type").isTextual()) {
            String type = object.path("type").asText();
            object.putArray("type").add(type).add("null");
            object.remove("nullable");
        }
    }

    private static Path repoRoot() {
        Path dir = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        if (Files.isDirectory(dir.resolve("backend")) && Files.exists(dir.resolve("pom.xml"))) {
            return dir;
        }
        return dir.getParent();
    }
}
