package br.com.engine.response;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Testes sem dependências externas, no mesmo formato do DiskManagerTest.
 * Rode o main() (IntelliJ: seta verde ao lado do main).
 * Cada teste usa um diretório temporário novo, apagado no final.
 */
public class ResponseManagerTest {

    static final String RESPONSE_FILE = "engineResponse.jsonl";

    @FunctionalInterface
    interface TestBody {
        void run(Path dir) throws Exception;
    }

    // ---------- mini framework ----------

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static void assertEquals(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + " -> esperado: " + expected + ", obtido: " + actual);
        }
    }

    // ---------- helpers ----------

    static ResponseManager open(Path dir) {
        return new ResponseManager(dir.resolve(RESPONSE_FILE).toString());
    }

    static List<String> lines(Path dir) throws Exception {
        return Files.readAllLines(dir.resolve(RESPONSE_FILE), StandardCharsets.UTF_8);
    }

    static void deleteRecursively(Path dir) throws Exception {
        try (Stream<Path> s = Files.walk(dir)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    // ---------- testes ----------

    public static void main(String[] args) throws Exception {
        Map<String, TestBody> tests = new LinkedHashMap<>();

        tests.put("put bem-sucedido responde ok", dir -> {
            open(dir).buildPutResponse(true, 1L);
            assertEquals(List.of("{\"id\": 1, \"status\": \"ok\"}"), lines(dir), "resposta");
        });

        tests.put("put com falha responde internal_error", dir -> {
            open(dir).buildPutResponse(false, 1L);
            assertEquals(List.of("{\"id\": 1, \"status\": \"internal_error\", \"message\": \"put_failed\"}"),
                    lines(dir), "resposta");
        });

        tests.put("get encontrado responde ok com o valor", dir -> {
            open(dir).buildGetResponse(true, 2L, "abc");
            assertEquals(List.of("{\"id\": 2, \"status\": \"ok\", \"value\": \"abc\"}"), lines(dir), "resposta");
        });

        tests.put("get não encontrado responde not_found sem valor", dir -> {
            open(dir).buildGetResponse(false, 2L, null);
            assertEquals(List.of("{\"id\": 2, \"status\": \"not_found\"}"), lines(dir), "resposta");
        });

        tests.put("delete bem-sucedido responde ok", dir -> {
            open(dir).buildDeleteResponse(true, 3L);
            assertEquals(List.of("{\"id\": 3, \"status\": \"ok\"}"), lines(dir), "resposta");
        });

        tests.put("delete de chave inexistente responde not_found", dir -> {
            open(dir).buildDeleteResponse(false, 3L);
            assertEquals(List.of("{\"id\": 3, \"status\": \"not_found\"}"), lines(dir), "resposta");
        });

        tests.put("verify sem corrupção responde ok", dir -> {
            open(dir).buildVerifyResponse(true, 4L);
            assertEquals(List.of("{\"id\": 4, \"status\": \"ok\"}"), lines(dir), "resposta");
        });

        tests.put("verify com corrupção responde internal_error", dir -> {
            open(dir).buildVerifyResponse(false, 4L);
            assertEquals(List.of("{\"id\": 4, \"status\": \"internal_error\", \"message\": \"verify_failed\"}"),
                    lines(dir), "resposta");
        });

        tests.put("respostas saem uma por linha, na ordem das operações", dir -> {
            ResponseManager response = open(dir);
            response.buildPutResponse(true, 1L);
            response.buildGetResponse(true, 2L, "alfa");
            response.buildDeleteResponse(false, 3L);
            assertEquals(List.of(
                    "{\"id\": 1, \"status\": \"ok\"}",
                    "{\"id\": 2, \"status\": \"ok\", \"value\": \"alfa\"}",
                    "{\"id\": 3, \"status\": \"not_found\"}"), lines(dir), "respostas");
        });

        tests.put("aspas, barras e quebras de linha no valor são escapadas", dir -> {
            open(dir).buildGetResponse(true, 5L, "a\"b\\c\nd\te");
            assertEquals(List.of("{\"id\": 5, \"status\": \"ok\", \"value\": \"a\\\"b\\\\c\\nd\\te\"}"),
                    lines(dir), "resposta");
        });

        tests.put("acentos e unicode são gravados em UTF-8", dir -> {
            open(dir).buildGetResponse(true, 6L, "ação ✓ 日本");
            assertEquals(List.of("{\"id\": 6, \"status\": \"ok\", \"value\": \"ação ✓ 日本\"}"),
                    lines(dir), "resposta");
        });

        tests.put("valor vazio é gravado como string vazia", dir -> {
            open(dir).buildGetResponse(true, 7L, "");
            assertEquals(List.of("{\"id\": 7, \"status\": \"ok\", \"value\": \"\"}"), lines(dir), "resposta");
        });

        tests.put("nova execução limpa as respostas anteriores", dir -> {
            ResponseManager first = open(dir);
            first.buildPutResponse(true, 1L);
            first.buildPutResponse(true, 2L);

            ResponseManager second = open(dir);
            second.buildPutResponse(true, 3L);
            assertEquals(List.of("{\"id\": 3, \"status\": \"ok\"}"), lines(dir), "só a resposta nova");
        });

        tests.put("arquivo é criado vazio mesmo sem operações", dir -> {
            open(dir);
            check(Files.exists(dir.resolve(RESPONSE_FILE)), "arquivo deveria existir");
            check(lines(dir).isEmpty(), "arquivo deveria estar vazio");
        });

        // ---------- execução ----------

        int passed = 0, failed = 0;
        for (Map.Entry<String, TestBody> t : tests.entrySet()) {
            Path dir = Files.createTempDirectory("responsemanager-test");
            try {
                t.getValue().run(dir);
                System.out.println("PASS  " + t.getKey());
                passed++;
            } catch (Throwable e) {
                System.out.println("FAIL  " + t.getKey() + "  ->  " + e);
                failed++;
            } finally {
                deleteRecursively(dir);
            }
        }
        System.out.println();
        System.out.println(passed + " passaram, " + failed + " falharam");
        if (failed > 0) System.exit(1);
    }
}
