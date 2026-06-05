package org.geolatte.repro;

import org.geolatte.geom.FeatureCollection;
import org.geolatte.geom.json.jackson3.GeolatteGeomModule;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Minimal reproduction for geolatte-geojson-jackson3.
 *
 * <p>A GeoJSON {@code Feature} whose {@code properties} contains an array (or nested
 * object) value cannot be deserialized: {@code GeoJsonFeatureReader.read(..)} coerces
 * every non-int property value through the string accessor ({@code asText()} /
 * {@code asString()}). Under Jackson 2, {@code ArrayNode/ObjectNode.asText()} returned
 * {@code ""} silently; under Jackson 3, {@code asString()} performs strict coercion and
 * throws {@code JsonNodeException} for container nodes.</p>
 *
 * <p>Run with {@code mvn test}:</p>
 * <ul>
 *   <li>{@link #scalarPropertiesDeserialize()} &mdash; passes</li>
 *   <li>{@link #arrayValuedPropertyDeserializes()} &mdash; FAILS (demonstrates the bug)</li>
 * </ul>
 */
class FeatureArrayPropertyTest {

    private static final JsonMapper MAPPER =
            JsonMapper.builder().addModule(new GeolatteGeomModule()).build();

    /** Baseline: a feature with only scalar properties deserializes fine. */
    @Test
    void scalarPropertiesDeserialize() {
        String geoJson = """
                {
                  "type": "FeatureCollection",
                  "features": [
                    {
                      "type": "Feature",
                      "geometry": { "type": "Point", "coordinates": [8.5, 47.4] },
                      "properties": { "name": "x", "count": 3 }
                    }
                  ]
                }
                """;

        FeatureCollection<?, ?> fc = MAPPER.readValue(geoJson, FeatureCollection.class);

        assertEquals(1, fc.getFeatures().size());
    }

    /**
     * Same feature, but one property is an array.
     *
     * <p>Expected: a FeatureCollection with 1 feature.</p>
     *
     * <p>Actual (Jackson 3):</p>
     * <pre>
     * tools.jackson.databind.exc.JsonNodeException:
     *   'ArrayNode' method `asString()` cannot coerce value [...(5 elements)]
     *   to `java.lang.String`: value type not coercible
     * </pre>
     */
    @Test
    void arrayValuedPropertyDeserializes() {
        String geoJson = """
                {
                  "type": "FeatureCollection",
                  "features": [
                    {
                      "type": "Feature",
                      "geometry": { "type": "Point", "coordinates": [8.5, 47.4] },
                      "properties": { "name": "x", "stopoverIds": [0, 1, 2, 3, 4] }
                    }
                  ]
                }
                """;

        FeatureCollection<?, ?> fc = MAPPER.readValue(geoJson, FeatureCollection.class);

        assertEquals(1, fc.getFeatures().size());
    }
}