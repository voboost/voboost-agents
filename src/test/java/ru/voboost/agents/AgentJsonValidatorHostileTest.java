package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AgentJsonValidatorHostileTest {
    @Test
    void completeGrammarAcceptsNestedValuesEscapesAndNumberForms() {
        String[] valid = {
            "{}",
            "[]",
            " { \"array\" : [true,false,null,-12,0,3.14,6e2,7E-3,8E+4] } ",
            "{\"escapes\":\"\\\"\\\\\\/\\b\\f\\n\\r\\t\\u0410\"}",
            "[{},[],\"text\",123456789]"
        };
        for (String value : valid) {
            assertDoesNotThrow(
                    new org.junit.jupiter.api.function.Executable() {
                        @Override
                        public void execute() {
                            AgentJsonValidator.validate(value);
                        }
                    },
                    value);
        }
    }

    @Test
    void hostileMalformedCorpusFailsAtTheExactGrammarBoundary() {
        String[] invalid = {
            "",
            " ",
            "{} trailing",
            "{\"a\":1,\"a\":2}",
            "{a:1}",
            "{\"a\" 1}",
            "{\"a\":1 \"b\":2}",
            "[1 2]",
            "[1,]",
            "tru",
            "truth",
            "01",
            "-",
            "1.",
            "1e",
            "1e+",
            "\"unterminated",
            "\"escape\\",
            "\"bad\\x\"",
            "\"short\\u12\"",
            "\"bad\\u12xz\"",
            "\"control\u0001\""
        };
        for (String value : invalid) {
            boolean rejected = false;
            try {
                AgentJsonValidator.validate(value);
            } catch (IllegalArgumentException expected) {
                rejected = expected.getMessage().contains("@");
            }
            assertTrue(rejected, value);
        }
        boolean missingRejected = false;
        try {
            AgentJsonValidator.validate(null);
        } catch (IllegalArgumentException expected) {
            missingRejected = "missing-json".equals(expected.getMessage());
        }
        assertTrue(missingRejected);
    }
}
