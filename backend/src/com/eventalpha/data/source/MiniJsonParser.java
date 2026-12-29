package com.eventalpha.data.source;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MiniJsonParser {
    private MiniJsonParser() {
    }

    public static Object parse(String json) {
        if (json == null) {
            throw new IllegalArgumentException("json must not be null");
        }
        Parser parser = new Parser(json);
        Object value = parser.parseValue();
        parser.skipWhitespace();
        if (!parser.isEnd()) {
            throw new IllegalArgumentException("Unexpected trailing content at position " + parser.position());
        }
        return value;
    }

    private static final class Parser {
        private final String source;
        private int index;

        private Parser(String source) {
            this.source = source;
            this.index = 0;
        }

        private int position() {
            return index;
        }

        private boolean isEnd() {
            return index >= source.length();
        }

        private void skipWhitespace() {
            while (!isEnd()) {
                char ch = source.charAt(index);
                if (ch == ' ' || ch == '\n' || ch == '\r' || ch == '\t') {
                    index++;
                } else {
                    return;
                }
            }
        }

        private Object parseValue() {
            skipWhitespace();
            if (isEnd()) {
                throw error("Unexpected end of JSON input");
            }

            char ch = source.charAt(index);
            return switch (ch) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't' -> parseLiteral("true", Boolean.TRUE);
                case 'f' -> parseLiteral("false", Boolean.FALSE);
                case 'n' -> parseLiteral("null", null);
                default -> parseNumber();
            };
        }

        private Map<String, Object> parseObject() {
            expect('{');
            skipWhitespace();
            Map<String, Object> map = new LinkedHashMap<>();
            if (peek('}')) {
                expect('}');
                return map;
            }

            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object value = parseValue();
                map.put(key, value);
                skipWhitespace();

                if (peek(',')) {
                    expect(',');
                    continue;
                }
                if (peek('}')) {
                    expect('}');
                    break;
                }
                throw error("Expected ',' or '}' in object");
            }
            return map;
        }

        private List<Object> parseArray() {
            expect('[');
            skipWhitespace();
            List<Object> list = new ArrayList<>();
            if (peek(']')) {
                expect(']');
                return list;
            }

            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (peek(',')) {
                    expect(',');
                    continue;
                }
                if (peek(']')) {
                    expect(']');
                    break;
                }
                throw error("Expected ',' or ']' in array");
            }
            return list;
        }

        private String parseString() {
            expect('"');
            StringBuilder builder = new StringBuilder();
            while (!isEnd()) {
                char ch = source.charAt(index++);
                if (ch == '"') {
                    return builder.toString();
                }
                if (ch != '\\') {
                    builder.append(ch);
                    continue;
                }
                if (isEnd()) {
                    throw error("Unexpected end in escape sequence");
                }
                char escape = source.charAt(index++);
                switch (escape) {
                    case '"', '\\', '/' -> builder.append(escape);
                    case 'b' -> builder.append('\b');
                    case 'f' -> builder.append('\f');
                    case 'n' -> builder.append('\n');
                    case 'r' -> builder.append('\r');
                    case 't' -> builder.append('\t');
                    case 'u' -> builder.append(parseUnicode());
                    default -> throw error("Unsupported escape '\\" + escape + "'");
                }
            }
            throw error("Unterminated string literal");
        }

        private char parseUnicode() {
            if (index + 4 > source.length()) {
                throw error("Invalid unicode escape");
            }
            String hex = source.substring(index, index + 4);
            index += 4;
            try {
                return (char) Integer.parseInt(hex, 16);
            } catch (NumberFormatException exception) {
                throw error("Invalid unicode digits: " + hex);
            }
        }

        private Object parseLiteral(String literal, Object value) {
            if (!source.startsWith(literal, index)) {
                throw error("Invalid literal");
            }
            index += literal.length();
            return value;
        }

        private Number parseNumber() {
            int start = index;
            if (peek('-')) {
                index++;
            }
            consumeDigits();
            if (peek('.')) {
                index++;
                consumeDigits();
            }
            if (peek('e') || peek('E')) {
                index++;
                if (peek('+') || peek('-')) {
                    index++;
                }
                consumeDigits();
            }
            String raw = source.substring(start, index);
            try {
                if (raw.contains(".") || raw.contains("e") || raw.contains("E")) {
                    return Double.parseDouble(raw);
                }
                long longValue = Long.parseLong(raw);
                if (longValue >= Integer.MIN_VALUE && longValue <= Integer.MAX_VALUE) {
                    return (int) longValue;
                }
                return longValue;
            } catch (NumberFormatException exception) {
                throw error("Invalid number: " + raw);
            }
        }

        private void consumeDigits() {
            int start = index;
            while (!isEnd() && Character.isDigit(source.charAt(index))) {
                index++;
            }
            if (start == index) {
                throw error("Expected numeric digit");
            }
        }

        private boolean peek(char expected) {
            return !isEnd() && source.charAt(index) == expected;
        }

        private void expect(char expected) {
            if (isEnd() || source.charAt(index) != expected) {
                throw error("Expected '" + expected + "'");
            }
            index++;
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at position " + index);
        }
    }
}
