package ru.voboost.agents;

import java.util.HashSet;
import java.util.Set;

/** Minimal strict JSON grammar validator that rejects duplicate object fields. */
public final class AgentJsonValidator {
    private AgentJsonValidator() {}

    public static void validate(String raw) {
        if (raw == null) throw new IllegalArgumentException("missing-json");
        Parser parser = new Parser(raw);
        parser.skipWhitespace();
        parser.readValue();
        parser.skipWhitespace();
        if (!parser.atEnd()) throw parser.error("trailing-data");
    }

    private static final class Parser {
        private final String raw;
        private int position;

        Parser(String raw) {
            this.raw = raw;
        }

        boolean atEnd() {
            return position == raw.length();
        }

        void skipWhitespace() {
            while (!atEnd()) {
                char value = raw.charAt(position);
                if (value != ' ' && value != '\t' && value != '\n' && value != '\r') return;
                position++;
            }
        }

        void readValue() {
            skipWhitespace();
            if (atEnd()) throw error("missing-value");
            char value = raw.charAt(position);
            if (value == '{') {
                readObject();
            } else if (value == '[') {
                readArray();
            } else if (value == '"') {
                readString();
            } else if (value == 't') {
                readLiteral("true");
            } else if (value == 'f') {
                readLiteral("false");
            } else if (value == 'n') {
                readLiteral("null");
            } else {
                readNumber();
            }
        }

        void readObject() {
            expect('{');
            skipWhitespace();
            if (consume('}')) return;
            Set<String> keys = new HashSet<>();
            while (true) {
                skipWhitespace();
                String key = readString();
                if (!keys.add(key)) throw error("duplicate-field:" + key);
                skipWhitespace();
                expect(':');
                readValue();
                skipWhitespace();
                if (consume('}')) return;
                expect(',');
            }
        }

        void readArray() {
            expect('[');
            skipWhitespace();
            if (consume(']')) return;
            while (true) {
                readValue();
                skipWhitespace();
                if (consume(']')) return;
                expect(',');
            }
        }

        String readString() {
            expect('"');
            StringBuilder value = new StringBuilder();
            while (!atEnd()) {
                char current = raw.charAt(position++);
                if (current == '"') return value.toString();
                if (current < 0x20) throw error("control-character");
                if (current != '\\') {
                    value.append(current);
                    continue;
                }
                if (atEnd()) throw error("incomplete-escape");
                char escaped = raw.charAt(position++);
                switch (escaped) {
                    case '"':
                    case '\\':
                    case '/':
                        value.append(escaped);
                        break;
                    case 'b':
                        value.append('\b');
                        break;
                    case 'f':
                        value.append('\f');
                        break;
                    case 'n':
                        value.append('\n');
                        break;
                    case 'r':
                        value.append('\r');
                        break;
                    case 't':
                        value.append('\t');
                        break;
                    case 'u':
                        value.append(readUnicode());
                        break;
                    default:
                        throw error("invalid-escape");
                }
            }
            throw error("unterminated-string");
        }

        char readUnicode() {
            if (position + 4 > raw.length()) throw error("incomplete-unicode");
            int decoded = 0;
            for (int index = 0; index < 4; index++) {
                int digit = Character.digit(raw.charAt(position++), 16);
                if (digit < 0) throw error("invalid-unicode");
                decoded = decoded * 16 + digit;
            }
            return (char) decoded;
        }

        void readLiteral(String literal) {
            if (!raw.regionMatches(position, literal, 0, literal.length())) {
                throw error("invalid-literal");
            }
            position += literal.length();
        }

        void readNumber() {
            int start = position;
            consume('-');
            if (consume('0')) {
                if (!atEnd() && Character.isDigit(raw.charAt(position))) {
                    throw error("leading-zero");
                }
            } else {
                readDigits();
            }
            if (consume('.')) readDigits();
            if (consume('e') || consume('E')) {
                if (!consume('+')) consume('-');
                readDigits();
            }
            if (position == start) throw error("invalid-value");
        }

        void readDigits() {
            int start = position;
            while (!atEnd() && Character.isDigit(raw.charAt(position))) position++;
            if (position == start) throw error("missing-digit");
        }

        boolean consume(char expected) {
            if (!atEnd() && raw.charAt(position) == expected) {
                position++;
                return true;
            }
            return false;
        }

        void expect(char expected) {
            if (!consume(expected)) throw error("expected-" + expected);
        }

        IllegalArgumentException error(String reason) {
            return new IllegalArgumentException(reason + "@" + position);
        }
    }
}
