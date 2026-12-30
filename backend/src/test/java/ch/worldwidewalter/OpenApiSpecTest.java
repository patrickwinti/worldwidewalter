package ch.worldwidewalter;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
 *   <li>the input length limits in the contract match {@code MAX_INPUT_LENGTH} and
 *       {@code MAX_NAME_LENGTH} in the frontend.</li>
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
        JsonMapper mapper = new JsonMapper();
        var contract = operations(mapper.readTree(Files.readString(
                Path.of(BUNDLE_PATH).toAbsolutePath(), StandardCharsets.UTF_8)));
        var served = operations(mapper.readTree(fetchSpec()));

        assertEquals(contract, served,
                "The operations the application serves have drifted from api/openapi.yaml.");
    }

    /**
     * The input limits exist twice: as {@code maxLength} in the contract, which the backend
     * enforces through Bean Validation on the generated DTOs, and as constants in the settings of
     * the frontend, which size the input fields. The generated
     * TypeScript client carries no constraints, so nothing else notices when the two disagree
     * and players start getting 400s for text the UI let them type.
     */
    @Test
    void inputLimitsMatchTheFrontend() throws Exception {
        JsonNode schemas = new JsonMapper()
                .readTree(Files.readString(Path.of(BUNDLE_PATH).toAbsolutePath(), StandardCharsets.UTF_8))
                .path("components").path("schemas");
        int nameLimit = frontendLimit("MAX_NAME_LENGTH");
        assertLimit(nameLimit, schemas.path("PlayerJoinRequestDto").path("properties").path("playerName"));
        assertLimit(nameLimit, schemas.path("GameCreationRequestDto").path("properties").path("playerName"));
        assertLimit(frontendLimit("MAX_INPUT_LENGTH"),
                schemas.path("PropositionSubmissionDto").path("properties").path("gaps").path("items"));
    }

    private static void assertLimit(int frontendLimit, JsonNode field) {
        assertEquals(frontendLimit, field.path("maxLength").asInt(-1),
                "maxLength in api/ must equal the limit in " + FRONTEND_SETTINGS + ": " + field);
    }

    private static int frontendLimit(String constant) throws Exception {
        Path settings = repoRoot().resolve(FRONTEND_SETTINGS);
        Matcher matcher = Pattern.compile("export\\s+const\\s+" + constant + "\\s*=\\s*(\\d+)")
                .matcher(Files.readString(settings, StandardCharsets.UTF_8));
        assertTrue(matcher.find(), constant + " not found in " + settings);
        return Integer.parseInt(matcher.group(1));
    }

    /** "POST /api/games" for every operation of an OpenAPI document, sorted. */
    private static TreeSet<String> operations(JsonNode document) {
        TreeSet<String> operations = new TreeSet<>();
        for (Map.Entry<String, JsonNode> path : document.path("paths").properties()) {
            path.getValue().propertyNames().forEach(method ->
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
    private static String normalise(String json) {
        JsonMapper mapper = JsonMapper.builder()
                .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .build();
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
        if (object.path("nullable").asBoolean(false) && object.path("type").isString()) {
            String type = object.path("type").asString();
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
