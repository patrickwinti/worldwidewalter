package ch.worldwidewalter.config;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.type.LogicalType;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * How the API reads and writes JSON: strictly by the types of the contract, and with one wire
 * format for its {@code *InUtc} timestamps.
 *
 * <p>The DTOs carrying them are generated from {@code api/openapi.yaml} and so cannot be
 * annotated with {@code @JsonFormat} individually. The format is pinned here instead, for
 * every {@link Instant} the application reads or writes: {@code yyyy-MM-dd HH:mm:ss} in UTC.
 */
@Configuration
public class JacksonConfig {

    /** The one timestamp format the API speaks; UTC, no zone suffix. */
    private static final DateTimeFormatter UTC_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    /**
     * Registers the UTC timestamp format for {@link Instant} on the application's ObjectMapper.
     *
     * @return the Jackson module holding the serialiser and deserialiser
     */
    @Bean
    public SimpleModule utcTimestampModule() {
        return new SimpleModule("utc-timestamp")
                .addSerializer(Instant.class, new UtcTimestampSerializer())
                .addDeserializer(Instant.class, new UtcTimestampDeserializer());
    }

    /**
     * Refuses a value of another type than the contract says with a 400. Jackson would convert it
     * silently: 1.5 rounds became one round, and the number 1 the answer "1".
     *
     * @return the customizer Spring Boot applies to the application's ObjectMapper
     */
    @Bean
    public JsonMapperBuilderCustomizer strictTypes() {
        return builder -> builder
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                // The switch above does not cover texts.
                .withCoercionConfig(LogicalType.Textual, texts -> texts
                        .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail));
    }

    private static final class UtcTimestampSerializer extends ValueSerializer<Instant> {
        @Override
        public void serialize(Instant value, JsonGenerator gen, SerializationContext context) {
            gen.writeString(UTC_TIMESTAMP.format(value));
        }
    }

    private static final class UtcTimestampDeserializer extends ValueDeserializer<Instant> {
        @Override
        public Instant deserialize(JsonParser parser, DeserializationContext context) {
            return LocalDateTime.parse(parser.getString(), UTC_TIMESTAMP).toInstant(ZoneOffset.UTC);
        }
    }
}
