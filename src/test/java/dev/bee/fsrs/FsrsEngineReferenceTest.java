package dev.bee.fsrs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

final class FsrsEngineReferenceTest {
    private static final double FLOAT_TOLERANCE = 1.0e-9;
    private static final Path REFERENCE_CASES = Path.of("testdata", "upstream-reference-cases.json");

    @Test
    void referenceFixtureHasRequiredCoverage() throws Exception {
        Map<String, Object> root = loadReferenceCases();
        assertEquals(1, ((Number) root.get("schemaVersion")).intValue());

        List<Map<String, Object>> cases = cases(root);
        assertTrue(cases.size() >= 30, "expected broad generated reference coverage");

        Set<String> kinds = new TreeSet<>();
        Set<String> initialRatings = new TreeSet<>();
        Set<String> reviewRatings = new TreeSet<>();
        Set<Integer> elapsedDays = new TreeSet<>();
        boolean hasIntervalClampToOne = false;
        boolean hasIntervalClampToMax = false;
        boolean hasShortTerm = false;
        boolean hasValidation = false;

        for (Map<String, Object> testCase : cases) {
            String kind = string(testCase, "kind");
            kinds.add(kind);
            if ("initial".equals(kind)) {
                initialRatings.add(string(testCase, "rating"));
            }
            if ("review".equals(kind)) {
                reviewRatings.add(string(testCase, "rating"));
                elapsedDays.add(integer(testCase, "elapsedDays"));
            }
            if ("interval".equals(kind) && string(testCase, "name").contains("one_day")) {
                hasIntervalClampToOne = true;
            }
            if ("interval".equals(kind) && string(testCase, "name").contains("maximum_interval")) {
                hasIntervalClampToMax = true;
            }
            hasShortTerm |= "shortTerm".equals(kind);
            hasValidation |= "validation".equals(kind);
        }

        assertEquals(Set.of("initial", "interval", "review", "shortTerm", "validation"), kinds);
        assertEquals(Set.of("AGAIN", "EASY", "GOOD", "HARD"), initialRatings);
        assertEquals(Set.of("AGAIN", "EASY", "GOOD", "HARD"), reviewRatings);
        assertEquals(Set.of(0, 1, 2, 7, 30, 365), elapsedDays);
        assertTrue(hasIntervalClampToOne, "fixture should cover minimum interval clamping");
        assertTrue(hasIntervalClampToMax, "fixture should cover maximum interval clamping");
        assertTrue(hasShortTerm, "fixture should cover short-term stability");
        assertTrue(hasValidation, "fixture should cover validation behavior");
    }

    @Test
    void plannedApiMatchesGeneratedReferenceCases() throws Exception {
        Map<String, Object> root = loadReferenceCases();
        Api api = Api.load();
        Object parameters = api.latestParameters();
        Object engine = api.createEngine(parameters);

        for (Map<String, Object> testCase : cases(root)) {
            switch (string(testCase, "kind")) {
                case "initial" -> assertInitialCase(api, engine, testCase);
                case "review" -> assertReviewCase(api, engine, testCase);
                case "interval" -> assertIntervalCase(api, engine, testCase);
                case "shortTerm" -> assertShortTermCase(api, engine, testCase);
                case "validation" -> assertValidationCase(api, engine, testCase);
                default -> fail("unknown reference case kind: " + testCase.get("kind"));
            }
        }
    }

    private static void assertInitialCase(Api api, Object engine, Map<String, Object> testCase)
            throws Exception {
        Object state = api.invoke(
                engine,
                "initialState",
                new Class<?>[] {api.ratingClass},
                api.rating(string(testCase, "rating")));
        assertState(api, map(testCase, "expectedInitialState"), state, string(testCase, "name"));
    }

    private static void assertReviewCase(Api api, Object engine, Map<String, Object> testCase)
            throws Exception {
        Object previousState = api.memoryState(map(testCase, "previousState"));
        Object rating = api.rating(string(testCase, "rating"));
        int elapsedDays = integer(testCase, "elapsedDays");
        double desiredRetention = decimal(testCase, "desiredRetention");
        int maximumInterval = integer(testCase, "maximumInterval");
        String name = string(testCase, "name");

        double retrievability = ((Number) api.invoke(
                        engine,
                        "retrievability",
                        new Class<?>[] {api.memoryStateClass, int.class},
                        previousState,
                        elapsedDays))
                .doubleValue();
        assertClose(decimal(testCase, "expectedRetrievability"), retrievability, name + " retrievability");

        Object nextState = api.invoke(
                engine,
                "nextState",
                new Class<?>[] {api.memoryStateClass, api.ratingClass, int.class},
                previousState,
                rating,
                elapsedDays);
        assertState(api, map(testCase, "expectedNextState"), nextState, name + " next state");

        int interval = ((Number) api.invoke(
                        engine,
                        "nextIntervalDays",
                        new Class<?>[] {double.class, double.class, int.class},
                        api.stability(nextState),
                        desiredRetention,
                        maximumInterval))
                .intValue();
        assertEquals(integer(testCase, "expectedNextIntervalDays"), interval, name + " interval");

        Object reviewInput = api.reviewInput(previousState, rating, elapsedDays, desiredRetention, maximumInterval);
        Object reviewOutput = api.invoke(engine, "review", new Class<?>[] {api.reviewInputClass}, reviewInput);
        Object outputState = api.invoke(reviewOutput, "nextState", new Class<?>[0]);
        assertState(api, map(testCase, "expectedNextState"), outputState, name + " review output state");
        assertClose(
                decimal(testCase, "expectedRetrievability"),
                ((Number) api.invoke(reviewOutput, "retrievability", new Class<?>[0])).doubleValue(),
                name + " review output retrievability");
        assertEquals(
                integer(testCase, "expectedNextIntervalDays"),
                ((Number) api.invoke(reviewOutput, "nextIntervalDays", new Class<?>[0])).intValue(),
                name + " review output interval");
    }

    private static void assertIntervalCase(Api api, Object engine, Map<String, Object> testCase)
            throws Exception {
        int interval = ((Number) api.invoke(
                        engine,
                        "nextIntervalDays",
                        new Class<?>[] {double.class, double.class, int.class},
                        decimal(testCase, "stability"),
                        decimal(testCase, "desiredRetention"),
                        integer(testCase, "maximumInterval")))
                .intValue();
        assertEquals(integer(testCase, "expectedNextIntervalDays"), interval, string(testCase, "name"));
    }

    private static void assertShortTermCase(Api api, Object engine, Map<String, Object> testCase)
            throws Exception {
        double stability = ((Number) api.invoke(
                        engine,
                        "shortTermStability",
                        new Class<?>[] {double.class, api.ratingClass},
                        decimal(testCase, "stability"),
                        api.rating(string(testCase, "rating"))))
                .doubleValue();
        assertClose(decimal(testCase, "expectedShortTermStability"), stability, string(testCase, "name"));
    }

    private static void assertValidationCase(Api api, Object engine, Map<String, Object> testCase)
            throws Exception {
        String target = string(testCase, "target");
        Map<String, Object> payload = map(testCase, "payload");
        try {
            switch (target) {
                case "FsrsParameters.of" -> api.parametersFrom(payload);
                case "FsrsMemoryState" -> api.memoryState(payload);
                case "FsrsEngine.nextState" -> api.invoke(
                        engine,
                        "nextState",
                        new Class<?>[] {api.memoryStateClass, api.ratingClass, int.class},
                        api.memoryState(map(payload, "previousState")),
                        api.rating(string(payload, "rating")),
                        integer(payload, "elapsedDays"));
                case "FsrsEngine.nextIntervalDays" -> api.invoke(
                        engine,
                        "nextIntervalDays",
                        new Class<?>[] {double.class, double.class, int.class},
                        decimal(payload, "stability"),
                        decimal(payload, "desiredRetention"),
                        integer(payload, "maximumInterval"));
                default -> fail("unknown validation target: " + target);
            }
        } catch (InvocationTargetException e) {
            assertNotNull(e.getCause(), "validation failure should expose a cause");
            return;
        } catch (IllegalArgumentException e) {
            return;
        }
        fail(string(testCase, "name") + " should reject invalid input");
    }

    private static void assertState(Api api, Map<String, Object> expected, Object actual, String context)
            throws Exception {
        assertClose(decimal(expected, "stability"), api.stability(actual), context + " stability");
        assertClose(decimal(expected, "difficulty"), api.difficulty(actual), context + " difficulty");
    }

    private static void assertClose(double expected, double actual, String context) {
        assertEquals(expected, actual, FLOAT_TOLERANCE, context);
    }

    private static Map<String, Object> loadReferenceCases() throws IOException {
        return map(new JsonParser(Files.readString(REFERENCE_CASES)).parse());
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> cases(Map<String, Object> root) {
        return (List<Map<String, Object>>) root.get("cases");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    private static Map<String, Object> map(Map<String, Object> value, String key) {
        return map(value.get(key));
    }

    private static String string(Map<String, Object> value, String key) {
        return (String) value.get(key);
    }

    private static int integer(Map<String, Object> value, String key) {
        return ((Number) value.get(key)).intValue();
    }

    private static double decimal(Map<String, Object> value, String key) {
        Object raw = value.get(key);
        if ("NaN".equals(raw)) {
            return Double.NaN;
        }
        return ((Number) raw).doubleValue();
    }

    private static final class Api {
        private final Class<?> parametersClass;
        private final Class<?> engineClass;
        private final Class<?> memoryStateClass;
        private final Class<?> ratingClass;
        private final Class<?> reviewInputClass;

        private Api(
                Class<?> parametersClass,
                Class<?> engineClass,
                Class<?> memoryStateClass,
                Class<?> ratingClass,
                Class<?> reviewInputClass) {
            this.parametersClass = parametersClass;
            this.engineClass = engineClass;
            this.memoryStateClass = memoryStateClass;
            this.ratingClass = ratingClass;
            this.reviewInputClass = reviewInputClass;
        }

        static Api load() {
            try {
                return new Api(
                        Class.forName("dev.bee.fsrs.FsrsParameters"),
                        Class.forName("dev.bee.fsrs.FsrsEngine"),
                        Class.forName("dev.bee.fsrs.FsrsMemoryState"),
                        Class.forName("dev.bee.fsrs.FsrsRating"),
                        Class.forName("dev.bee.fsrs.FsrsReviewInput"));
            } catch (ClassNotFoundException e) {
                throw new AssertionError(
                        "planned FSRS API classes must exist under dev.bee.fsrs before reference tests can pass",
                        e);
            }
        }

        Object latestParameters() throws Exception {
            return invokeStatic(parametersClass, "latestDefault", new Class<?>[0]);
        }

        Object parametersFrom(Map<String, Object> payload) throws Exception {
            @SuppressWarnings("unchecked")
            List<Object> values = (List<Object>) payload.get("parameters");
            double[] parameters = new double[values.size()];
            for (int i = 0; i < values.size(); i++) {
                Object raw = values.get(i);
                parameters[i] = "NaN".equals(raw) ? Double.NaN : ((Number) raw).doubleValue();
            }
            return invokeStatic(parametersClass, "of", new Class<?>[] {double[].class}, parameters);
        }

        Object createEngine(Object parameters) throws Exception {
            try {
                return invokeStatic(engineClass, "create", new Class<?>[] {parametersClass}, parameters);
            } catch (NoSuchMethodException missingFactory) {
                throw new AssertionError("FsrsEngine should expose create(FsrsParameters)", missingFactory);
            }
        }

        Object memoryState(Map<String, Object> value) throws Exception {
            try {
                Constructor<?> constructor = memoryStateClass.getDeclaredConstructor(double.class, double.class);
                constructor.setAccessible(true);
                return constructor.newInstance(decimal(value, "stability"), decimal(value, "difficulty"));
            } catch (NoSuchMethodException missingConstructor) {
                return invokeStatic(
                        memoryStateClass,
                        "of",
                        new Class<?>[] {double.class, double.class},
                        decimal(value, "stability"),
                        decimal(value, "difficulty"));
            }
        }

        Object reviewInput(
                Object previousState,
                Object rating,
                int elapsedDays,
                double desiredRetention,
                int maximumInterval)
                throws Exception {
            Constructor<?> constructor = reviewInputClass.getDeclaredConstructor(
                    memoryStateClass, ratingClass, int.class, double.class, int.class);
            constructor.setAccessible(true);
            return constructor.newInstance(previousState, rating, elapsedDays, desiredRetention, maximumInterval);
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        Object rating(String name) {
            return Enum.valueOf((Class<? extends Enum>) ratingClass.asSubclass(Enum.class), name);
        }

        double stability(Object state) throws Exception {
            return ((Number) invokeAccessor(state, "stability", "getStability")).doubleValue();
        }

        double difficulty(Object state) throws Exception {
            return ((Number) invokeAccessor(state, "difficulty", "getDifficulty")).doubleValue();
        }

        Object invoke(Object target, String name, Class<?>[] parameterTypes, Object... args)
                throws Exception {
            Method method = findMethod(target.getClass(), name, parameterTypes);
            method.setAccessible(true);
            return method.invoke(target, args);
        }

        private Object invokeAccessor(Object target, String recordName, String getterName)
                throws Exception {
            try {
                return invoke(target, recordName, new Class<?>[0]);
            } catch (NoSuchMethodException missingRecordAccessor) {
                return invoke(target, getterName, new Class<?>[0]);
            }
        }
    }

    private static Object invokeStatic(Class<?> owner, String name, Class<?>[] parameterTypes, Object... args)
            throws Exception {
        Method method = findMethod(owner, name, parameterTypes);
        if (!Modifier.isStatic(method.getModifiers())) {
            throw new NoSuchMethodException(owner.getName() + "." + name + " is not static");
        }
        method.setAccessible(true);
        return method.invoke(null, args);
    }

    private static Method findMethod(Class<?> owner, String name, Class<?>[] parameterTypes)
            throws NoSuchMethodException {
        Class<?> cursor = owner;
        while (cursor != null) {
            for (Method method : cursor.getDeclaredMethods()) {
                if (method.getName().equals(name) && parametersMatch(method.getParameterTypes(), parameterTypes)) {
                    return method;
                }
            }
            for (Class<?> iface : cursor.getInterfaces()) {
                try {
                    return findMethod(iface, name, parameterTypes);
                } catch (NoSuchMethodException ignored) {
                    // Keep searching the class hierarchy.
                }
            }
            cursor = cursor.getSuperclass();
        }
        throw new NoSuchMethodException(owner.getName() + "." + name);
    }

    private static boolean parametersMatch(Class<?>[] actual, Class<?>[] expected) {
        if (actual.length != expected.length) {
            return false;
        }
        for (int i = 0; i < actual.length; i++) {
            if (!actual[i].isAssignableFrom(expected[i]) && !primitivePair(actual[i], expected[i])) {
                return false;
            }
        }
        return true;
    }

    private static boolean primitivePair(Class<?> actual, Class<?> expected) {
        return actual.isPrimitive() && expected.isPrimitive() && actual.getName().equals(expected.getName());
    }

    private static final class JsonParser {
        private final String source;
        private int index;

        JsonParser(String source) {
            this.source = source;
        }

        Object parse() {
            Object value = parseValue();
            skipWhitespace();
            if (index != source.length()) {
                throw error("unexpected trailing content");
            }
            return value;
        }

        private Object parseValue() {
            skipWhitespace();
            if (index >= source.length()) {
                throw error("unexpected end of JSON");
            }
            char current = source.charAt(index);
            if (current == '{') {
                return parseObject();
            }
            if (current == '[') {
                return parseArray();
            }
            if (current == '"') {
                return parseString();
            }
            if (current == 't') {
                expect("true");
                return Boolean.TRUE;
            }
            if (current == 'f') {
                expect("false");
                return Boolean.FALSE;
            }
            if (current == 'n') {
                expect("null");
                return null;
            }
            return parseNumber();
        }

        private Map<String, Object> parseObject() {
            expect('{');
            Map<String, Object> object = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                expect('}');
                return object;
            }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                object.put(key, parseValue());
                skipWhitespace();
                if (peek('}')) {
                    expect('}');
                    return object;
                }
                expect(',');
            }
        }

        private List<Object> parseArray() {
            expect('[');
            List<Object> array = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                expect(']');
                return array;
            }
            while (true) {
                array.add(parseValue());
                skipWhitespace();
                if (peek(']')) {
                    expect(']');
                    return array;
                }
                expect(',');
            }
        }

        private String parseString() {
            expect('"');
            StringBuilder builder = new StringBuilder();
            while (index < source.length()) {
                char current = source.charAt(index++);
                if (current == '"') {
                    return builder.toString();
                }
                if (current == '\\') {
                    if (index >= source.length()) {
                        throw error("unterminated escape");
                    }
                    char escaped = source.charAt(index++);
                    switch (escaped) {
                        case '"' -> builder.append('"');
                        case '\\' -> builder.append('\\');
                        case '/' -> builder.append('/');
                        case 'b' -> builder.append('\b');
                        case 'f' -> builder.append('\f');
                        case 'n' -> builder.append('\n');
                        case 'r' -> builder.append('\r');
                        case 't' -> builder.append('\t');
                        case 'u' -> builder.append(parseUnicodeEscape());
                        default -> throw error("unsupported escape: " + escaped);
                    }
                } else {
                    builder.append(current);
                }
            }
            throw error("unterminated string");
        }

        private char parseUnicodeEscape() {
            if (index + 4 > source.length()) {
                throw error("short unicode escape");
            }
            String hex = source.substring(index, index + 4);
            index += 4;
            return (char) Integer.parseInt(hex, 16);
        }

        private Number parseNumber() {
            int start = index;
            if (peek('-')) {
                index++;
            }
            while (index < source.length() && Character.isDigit(source.charAt(index))) {
                index++;
            }
            if (peek('.')) {
                index++;
                while (index < source.length() && Character.isDigit(source.charAt(index))) {
                    index++;
                }
            }
            if (peek('e') || peek('E')) {
                index++;
                if (peek('+') || peek('-')) {
                    index++;
                }
                while (index < source.length() && Character.isDigit(source.charAt(index))) {
                    index++;
                }
            }
            String raw = source.substring(start, index);
            if (raw.contains(".") || raw.contains("e") || raw.contains("E")) {
                return Double.parseDouble(raw);
            }
            return Long.parseLong(raw);
        }

        private void expect(String expected) {
            if (!source.startsWith(expected, index)) {
                throw error("expected " + expected);
            }
            index += expected.length();
        }

        private void expect(char expected) {
            skipWhitespace();
            if (index >= source.length() || source.charAt(index) != expected) {
                throw error("expected " + expected);
            }
            index++;
        }

        private boolean peek(char expected) {
            return index < source.length() && source.charAt(index) == expected;
        }

        private void skipWhitespace() {
            while (index < source.length() && Character.isWhitespace(source.charAt(index))) {
                index++;
            }
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at offset " + index);
        }
    }
}
