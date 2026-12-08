package br.com.engine.log;

import br.com.engine.operation.Operation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Testes de addOperation e da validação de entrada usada por esse método.
 * Rode o main() (IntelliJ: seta verde ao lado do main).
 * Cada teste usa um diretório temporário novo.
 */
public class LogManagerTest {

    @FunctionalInterface
    interface TestBody {
        void run(Path dir) throws Exception;
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static void assertEquals(Object expected, Object actual, String message) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(message + " -> esperado: " + expected + ", obtido: " + actual);
        }
    }

    static void assertThrows(Class<? extends Throwable> type, String message, TestBody body, Path dir) {
        try {
            body.run(dir);
        } catch (Throwable thrown) {
            if (type.isInstance(thrown)) return;
            throw new AssertionError(message + " -> lançou " + thrown.getClass().getSimpleName()
                    + " em vez de " + type.getSimpleName());
        }
        throw new AssertionError(message + " -> nenhuma exceção foi lançada");
    }

    static void assertOperation(Operation operation, Long id, String type, Long key, String value) {
        check(operation != null, "operação não deveria ser null");
        assertEquals(id, operation.id(), "id");
        assertEquals(type, operation.type(), "tipo");
        assertEquals(key, operation.key(), "chave");
        assertEquals(value, operation.value(), "valor");
    }

    static Path logFile(Path dir) {
        return dir.resolve("operations.jsonl");
    }

    static LogManager open(Path dir) {
        return new LogManager(logFile(dir).toString());
    }

    static List<String> readLines(Path dir) throws IOException {
        Path file = logFile(dir);
        if (!Files.exists(file)) return List.of();
        return Files.readAllLines(file, StandardCharsets.UTF_8);
    }

    static void writeJsonl(Path dir, String... lines) throws IOException {
        Files.write(logFile(dir), String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
    }

    static void deleteRecursively(Path dir) throws IOException {
        try (Stream<Path> stream = Files.walk(dir)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        }
    }

    public static void main(String[] args) throws Exception {
        Map<String, TestBody> tests = new LinkedHashMap<>();

        tests.put("1 - PUT válido é retornado e persistido", dir -> {
            Path file = logFile(dir);
            check(!Files.exists(file), "arquivo não deveria existir inicialmente");
            Operation operation = open(dir).addOperation(
                    "{\"id\":1,\"op\":\"put\",\"key\":10,\"value\":\"valor\"}");
            assertOperation(operation, 1L, "put", 10L, "valor");
            check(Files.exists(file), "arquivo deveria ser criado");
            assertEquals(List.of("{\"id\":1,\"op\":\"put\",\"key\":10,\"value\":\"valor\"}"),
                    readLines(dir), "conteúdo persistido");
        });

        tests.put("2 - GET válido não exige campo value", dir -> {
            Operation operation = open(dir).addOperation("{\"id\":2,\"op\":\"get\",\"key\":20}");
            assertOperation(operation, 2L, "get", 20L, null);
            assertEquals(1, readLines(dir).size(), "quantidade de linhas");
        });

        tests.put("3 - DELETE válido não exige campo value", dir -> {
            Operation operation = open(dir).addOperation("{\"id\":3,\"op\":\"delete\",\"key\":30}");
            assertOperation(operation, 3L, "delete", 30L, null);
            assertEquals(1, readLines(dir).size(), "quantidade de linhas");
        });

        tests.put("4 - VERIFY válido não exige chave nem valor", dir -> {
            Operation operation = open(dir).addOperation("{\"id\":4,\"op\":\"verify\"}");
            assertOperation(operation, 4L, "verify", null, null);
            assertEquals(1, readLines(dir).size(), "quantidade de linhas");
        });

        tests.put("5 - espaços externos são removidos antes de persistir", dir -> {
            Operation operation = open(dir).addOperation(
                    "   {\"id\":5,\"op\":\"put\",\"key\":50,\"value\":\"ok\"}   ");
            assertOperation(operation, 5L, "put", 50L, "ok");
            assertEquals("{\"id\":5,\"op\":\"put\",\"key\":50,\"value\":\"ok\"}",
                    readLines(dir).get(0), "linha persistida");
        });

        tests.put("6 - caracteres especiais e Unicode são preservados", dir -> {
            String value = "aspas \\\" barras \\\\ ação ✓ 日本";
            String json = "{\"id\":6,\"op\":\"put\",\"key\":60,\"value\":\""
                    + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
            Operation operation = open(dir).addOperation(json);
            assertOperation(operation, 6L, "put", 60L, value);
            assertEquals(json, readLines(dir).get(0), "linha UTF-8 persistida");
        });

        tests.put("7 - inclusões sequenciais acrescentam registros sem sobrescrever", dir -> {
            LogManager manager = open(dir);
            manager.addOperation("{\"id\":7,\"op\":\"verify\"}");
            manager.addOperation("{\"id\":8,\"op\":\"get\",\"key\":2}");
            manager.addOperation("{\"id\":9,\"op\":\"put\",\"key\":3,\"value\":\"a\"}");
            assertEquals(3, readLines(dir).size(), "quantidade de linhas");
        });

        tests.put("8 - inclusão em log preexistente preserva as linhas anteriores", dir -> {
            String existing = "{\"id\":10,\"op\":\"verify\"}";
            writeJsonl(dir, existing);
            open(dir).addOperation("{\"id\":11,\"op\":\"get\",\"key\":22}");
            assertEquals(List.of(existing, "{\"id\":11,\"op\":\"get\",\"key\":22}"),
                    readLines(dir), "linhas do log");
        });

        tests.put("9 - JSON malformado é rejeitado sem persistência", dir -> {
            assertThrows(IllegalArgumentException.class, "JSON malformado",
                    d -> open(d).addOperation("{\"id\":,"), dir);
            assertEquals(List.of(), readLines(dir), "nenhuma linha deve ser persistida");
        });

        tests.put("10 - entrada nula é rejeitada sem persistência", dir -> {
            assertThrows(IllegalArgumentException.class, "entrada nula",
                    d -> open(d).addOperation(null), dir);
            assertEquals(List.of(), readLines(dir), "nenhuma linha deve ser persistida");
        });

        tests.put("11 - entrada vazia ou em branco é rejeitada sem persistência", dir -> {
            for (String input : List.of("", "   ", "\t\n")) {
                assertThrows(IllegalArgumentException.class, "entrada em branco",
                        d -> open(d).addOperation(input), dir);
            }
            assertEquals(List.of(), readLines(dir), "nenhuma linha deve ser persistida");
        });

        tests.put("12 - campos comuns obrigatórios são validados", dir -> {
            List<String> invalidOperations = List.of(
                    "{\"op\":\"verify\"}",
                    "{\"id\":1}",
                    "{\"id\":1,\"op\":\"verifyx\"}",
                    "{\"id\":\"1\",\"op\":\"verify\"}"
            );
            for (String input : invalidOperations) {
                assertThrows(IllegalArgumentException.class, "campo obrigatório ou tipo inválido",
                        d -> open(d).addOperation(input), dir);
            }
            assertEquals(List.of(), readLines(dir), "nenhuma operação inválida deve ser persistida");
        });

        tests.put("13 - PUT exige chave e valor", dir -> {
            List<String> invalidOperations = List.of(
                    "{\"id\":1,\"op\":\"put\",\"value\":\"x\"}",
                    "{\"id\":1,\"op\":\"put\",\"key\":1}",
                    "{\"id\":1,\"op\":\"put\",\"key\":\"1\",\"value\":\"x\"}",
                    "{\"id\":1,\"op\":\"put\",\"key\":1,\"value\":null}"
            );
            for (String input : invalidOperations) {
                assertThrows(IllegalArgumentException.class, "PUT incompleto",
                        d -> open(d).addOperation(input), dir);
            }
            assertEquals(List.of(), readLines(dir), "nenhum PUT inválido deve ser persistido");
        });

        tests.put("14 - GET e DELETE exigem chave", dir -> {
            List<String> invalidOperations = List.of(
                    "{\"id\":1,\"op\":\"get\"}",
                    "{\"id\":2,\"op\":\"get\",\"key\":null}",
                    "{\"id\":3,\"op\":\"delete\"}",
                    "{\"id\":4,\"op\":\"delete\",\"key\":\"4\"}"
            );
            for (String input : invalidOperations) {
                assertThrows(IllegalArgumentException.class, "GET/DELETE incompleto",
                        d -> open(d).addOperation(input), dir);
            }
            assertEquals(List.of(), readLines(dir), "nenhuma operação inválida deve ser persistida");
        });

        tests.put("15 - falha ao abrir arquivo não retorna sucesso", dir -> {
            Path directoryAsFile = logFile(dir);
            Files.createDirectory(directoryAsFile);
            assertThrows(IOException.class, "gravação em diretório",
                    d -> open(d).addOperation("{\"id\":1,\"op\":\"verify\"}"), dir);
        });

        int passed = 0;
        int failed = 0;
        for (Map.Entry<String, TestBody> test : tests.entrySet()) {
            Path dir = Files.createTempDirectory("logmanager-test");
            try {
                test.getValue().run(dir);
                System.out.println("PASS  " + test.getKey());
                passed++;
            } catch (Throwable throwable) {
                System.out.println("FAIL  " + test.getKey() + "  ->  " + throwable);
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
