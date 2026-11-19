package org.shg.shared.financial;

import java.math.BigDecimal;
import java.math.RoundingMode;
import com.fasterxml.jackson.annotation.JsonValue;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Exact INR amount magnitude. No binary float, exponent syntax or implicit scale rounding. */
@JsonDeserialize(using = MoneyAmount.Deserializer.class)
public record MoneyAmount(BigDecimal value) {
    public MoneyAmount {
        if (value == null || value.signum() < 0 || value.scale() > 2 || value.precision() - value.scale() > 17) {
            throw new IllegalArgumentException("Invalid monetary amount");
        }
        value = value.setScale(2, RoundingMode.UNNECESSARY);
    }
    public static MoneyAmount of(String text) {
        if (text == null || !text.matches("[0-9]{1,17}(\\.[0-9]{1,2})?")) { throw new IllegalArgumentException("Money must be an exact decimal string"); }
        return new MoneyAmount(new BigDecimal(text));
    }
    @JsonValue public String text() { return value.toPlainString(); }
    public static final class Deserializer extends ValueDeserializer<MoneyAmount> {
        @Override public MoneyAmount deserialize(JsonParser parser, DeserializationContext context) {
            if (parser.currentToken() != JsonToken.VALUE_STRING) { throw new IllegalArgumentException("Money must be supplied as a JSON string"); }
            return MoneyAmount.of(parser.getString());
        }
    }
}
