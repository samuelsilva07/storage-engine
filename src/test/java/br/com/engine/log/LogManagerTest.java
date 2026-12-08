package br.com.engine.log;

import br.com.engine.operation.Operation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Testes sem bibliotecas externas.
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

        tests.put("1 - arquivo inexistente é criado na primeira inclusão", dir -> {
            Path file = logFile(dir);
            check(!Files.exists(file), "arquivo não deveria existir inicialmente");
            LogManager manager = open(dir);
            manager.addOperation("{\"id\":1,\"op\":\"put\",\"key\":10,\"value\":\"um\"}");
            check(Files.exists(file), "arquivo deveria ser criado");
            assertEquals(1, readLines(dir).size(), "quantidade de linhas");
        });

        tests.put("2 - construtor preserva arquivo preexistente", dir -> {
            writeJsonl(dir, "{\"id\":7,\"op\":\"get\",\"key\":70}");
            long before = Files.size(logFile(dir));
            open(dir);
            assertEquals(before, Files.size(logFile(dir)), "tamanho do arquivo");
            assertEquals(1, readLines(dir).size(), "quantidade de linhas");
        });

        tests.put("3 - diretório pai inexistente falha explicitamente na inclusão", dir -> {
            LogManager manager = new LogManager(dir.resolve("missing").resolve("log.jsonl").toString());
            assertThrows(IOException.class, "inclusão sem diretório pai",
                    d -> manager.addOperation("{\"id\":1,\"op\":\"verify\"}"), dir);
        });

        tests.put("4 - PUT válido é retornado e gravado", dir -> {
            Operation operation = open(dir).addOperation(
                    "{\"id\":1,\"op\":\"put\",\"key\":10,\"value\":\"valor\"}");
            assertOperation(operation, 1L, "put", 10L, "valor");
            assertEquals(1, readLines(dir).size(), "linhas JSONL");
        });

        tests.put("5 - GET válido é retornado com valor nulo", dir -> {
            Operation operation = open(dir).addOperation("{\"id\":2,\"op\":\"get\",\"key\":20}");
            assertOperation(operation, 2L, "get", 20L, null);
        });

        tests.put("6 - DELETE válido é retornado com valor nulo", dir -> {
            Operation operation = open(dir).addOperation("{\"id\":3,\"op\":\"delete\",\"key\":30}");
            assertOperation(operation, 3L, "delete", 30L, null);
        });

        tests.put("7 - VERIFY válido não possui chave nem valor", dir -> {
            Operation operation = open(dir).addOperation("{\"id\":4,\"op\":\"verify\"}");
            assertOperation(operation, 4L, "verify", null, null);
        });

        tests.put("8 - espaços externos são removidos sem alterar campos", dir -> {
            String json = "   {\"id\":5,\"op\":\"put\",\"key\":50,\"value\":\"ok\"}   ";
            Operation operation = open(dir).addOperation(json);
            assertOperation(operation, 5L, "put", 50L, "ok");
            assertEquals("{\"id\":5,\"op\":\"put\",\"key\":50,\"value\":\"ok\"}",
                    readLines(dir).get(0), "linha gravada");
        });

        tests.put("9 - caracteres especiais são preservados", dir -> {
            String value = "aspas \\\" barras \\\\ ação ✓ 日本";
            String json = "{\"id\":6,\"op\":\"put\",\"key\":60,\"value\":\""
                    + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
            Operation operation = open(dir).addOperation(json);
            assertOperation(operation, 6L, "put", 60L, value);
            assertEquals(operation, open(dir).getOperation(1L), "leitura após gravar");
        });

        tests.put("10 - inclusões sequenciais preservam todas as linhas", dir -> {
            LogManager manager = open(dir);
            manager.addOperation("{\"id\":101,\"op\":\"put\",\"key\":1,\"value\":\"a\"}");
            manager.addOperation("{\"id\":102,\"op\":\"get\",\"key\":2}");
            manager.addOperation("{\"id\":103,\"op\":\"delete\",\"key\":3}");
            assertEquals(3, readLines(dir).size(), "quantidade de linhas");
            assertOperation(manager.getOperation(1L), 101L, "put", 1L, "a");
            assertOperation(manager.getOperation(2L), 102L, "get", 2L, null);
            assertOperation(manager.getOperation(3L), 103L, "delete", 3L, null);
        });

        tests.put("11 - inclusão em log preexistente mantém linhas anteriores", dir -> {
            writeJsonl(dir, "{\"id\":1,\"op\":\"verify\"}");
            open(dir).addOperation("{\"id\":2,\"op\":\"get\",\"key\":22}");
            assertEquals(2, readLines(dir).size(), "quantidade de linhas");
            assertOperation(open(dir).getOperation(1L), 1L, "verify", null, null);
            assertOperation(open(dir).getOperation(2L), 2L, "get", 22L, null);
        });

        tests.put("12 - JSON inválido falha e não deixa linha persistida", dir -> {
            LogManager manager = open(dir);
            assertThrows(RuntimeException.class, "JSON inválido",
                    d -> manager.addOperation("{\"id\":,"), dir);
            assertEquals(0, readLines(dir).size(), "linha contaminante");
        });

        tests.put("13 - string vazia falha sem linha vazia persistida", dir -> {
            LogManager manager = open(dir);
            assertThrows(RuntimeException.class, "string vazia",
                    d -> manager.addOperation(""), dir);
            assertEquals(0, readLines(dir).size(), "linha vazia");
        });

        tests.put("13 - string nula falha de forma explícita", dir -> {
            LogManager manager = open(dir);
            assertThrows(NullPointerException.class, "string nula",
                    d -> manager.addOperation(null), dir);
        });

        tests.put("14 - falha de escrita não retorna operação como sucesso", dir -> {
            Path directoryAsFile = logFile(dir);
            try {
                Files.createDirectory(directoryAsFile);
                LogManager manager = new LogManager(directoryAsFile.toString());
                assertThrows(IOException.class, "gravação em diretório",
                        d -> manager.addOperation("{\"id\":1,\"op\":\"verify\"}"), dir);
            } finally {
                // Cleanup is handled by the runner.
            }
        });

        tests.put("15 - primeira, intermediária e última linha são recuperadas", dir -> {
            writeJsonl(dir,
                    "{\"id\":10,\"op\":\"put\",\"key\":1,\"value\":\"um\"}",
                    "{\"id\":20,\"op\":\"get\",\"key\":2}",
                    "{\"id\":30,\"op\":\"delete\",\"key\":3}");
            LogManager manager = open(dir);
            assertOperation(manager.getOperation(1L), 10L, "put", 1L, "um");
            assertOperation(manager.getOperation(2L), 20L, "get", 2L, null);
            assertOperation(manager.getOperation(3L), 30L, "delete", 3L, null);
        });

        tests.put("16 - id representa posição 1-based, não busca o campo id", dir -> {
            writeJsonl(dir,
                    "{\"id\":900,\"op\":\"get\",\"key\":9}",
                    "{\"id\":1000,\"op\":\"verify\"}");
            LogManager manager = open(dir);
            assertOperation(manager.getOperation(1L), 900L, "get", 9L, null);
            assertOperation(manager.getOperation(2L), 1000L, "verify", null, null);
        });

        tests.put("17 - arquivo vazio ou id após o fim falha claramente", dir -> {
            LogManager manager = open(dir);
            assertThrows(NoSuchElementException.class, "arquivo vazio",
                    d -> manager.getOperation(1L), dir);
            writeJsonl(dir, "{\"id\":1,\"op\":\"verify\"}");
            assertThrows(NoSuchElementException.class, "id após fim",
                    d -> manager.getOperation(2L), dir);
        });

        tests.put("18 - id zero ou negativo é rejeitado", dir -> {
            writeJsonl(dir, "{\"id\":1,\"op\":\"verify\"}");
            LogManager manager = open(dir);
            assertThrows(IllegalArgumentException.class, "id zero",
                    d -> manager.getOperation(0L), dir);
            assertThrows(IllegalArgumentException.class, "id negativo",
                    d -> manager.getOperation(-1L), dir);
        });

        tests.put("19 - id nulo é rejeitado claramente", dir -> {
            LogManager manager = open(dir);
            assertThrows(NullPointerException.class, "id nulo",
                    d -> manager.getOperation(null), dir);
        });

        tests.put("20 - arquivo ausente ou ilegível falha sem operação nula", dir -> {
            LogManager manager = open(dir);
            assertThrows(RuntimeException.class, "arquivo ausente",
                    d -> manager.getOperation(1L), dir);
        });

        tests.put("21 - linha em branco ou JSON inválido falha claramente", dir -> {
            writeJsonl(dir, "",
                    "{\"id\":,");
            LogManager manager = open(dir);
            assertThrows(RuntimeException.class, "linha em branco",
                    d -> manager.getOperation(1L), dir);
            assertThrows(RuntimeException.class, "linha inválida",
                    d -> manager.getOperation(2L), dir);
        });

        tests.put("22 - leitura pontual UTF-8 preserva Unicode", dir -> {
            writeJsonl(dir,
                    "{\"id\":1,\"op\":\"put\",\"key\":1,\"value\":\"ação ✓ 日本\"}");
            assertOperation(open(dir).getOperation(1L),
                    1L, "put", 1L, "ação ✓ 日本");
        });

        // Convenção escolhida para intervalos: [id, lastId), half-open.
        tests.put("23 - intervalo múltiplo respeita limites e ordem", dir -> {
            writeJsonl(dir,
                    "{\"id\":1,\"op\":\"verify\"}",
                    "{\"id\":2,\"op\":\"get\",\"key\":20}",
                    "{\"id\":3,\"op\":\"delete\",\"key\":30}",
                    "{\"id\":4,\"op\":\"verify\"}");
            List<Operation> operations = open(dir).getOperation(2L, 4L);
            assertEquals(2, operations.size(), "quantidade no intervalo");
            assertOperation(operations.get(0), 2L, "get", 20L, null);
            assertOperation(operations.get(1), 3L, "delete", 30L, null);
        });

        tests.put("24 - intervalo de uma operação é suportado", dir -> {
            writeJsonl(dir,
                    "{\"id\":1,\"op\":\"verify\"}",
                    "{\"id\":2,\"op\":\"get\",\"key\":20}");
            List<Operation> operations = open(dir).getOperation(1L, 2L);
            assertEquals(1, operations.size(), "quantidade no intervalo unitário");
            assertOperation(operations.get(0), 1L, "verify", null, null);
        });

        tests.put("25 - intervalo vazio para limites iguais retorna lista vazia", dir -> {
            writeJsonl(dir, "{\"id\":1,\"op\":\"verify\"}");
            assertEquals(List.of(), open(dir).getOperation(1L, 1L),
                    "intervalo igual");
        });

        tests.put("26 - intervalo externo é truncado aos registros existentes", dir -> {
            writeJsonl(dir,
                    "{\"id\":1,\"op\":\"verify\"}",
                    "{\"id\":2,\"op\":\"get\",\"key\":2}");
            List<Operation> operations = open(dir).getOperation(1L, 99L);
            assertEquals(2, operations.size(), "truncamento");
        });

        tests.put("27 - limites inválidos são rejeitados", dir -> {
            writeJsonl(dir, "{\"id\":1,\"op\":\"verify\"}");
            LogManager manager = open(dir);
            assertThrows(IllegalArgumentException.class, "início zero",
                    d -> manager.getOperation(0L, 1L), dir);
            assertThrows(IllegalArgumentException.class, "fim negativo",
                    d -> manager.getOperation(1L, -1L), dir);
            assertThrows(IllegalArgumentException.class, "início maior que fim",
                    d -> manager.getOperation(2L, 1L), dir);
            assertThrows(NullPointerException.class, "início nulo",
                    d -> manager.getOperation(null, 1L), dir);
            assertThrows(NullPointerException.class, "fim nulo",
                    d -> manager.getOperation(1L, null), dir);
        });

        tests.put("28 - arquivo vazio ou ausente na leitura por intervalo falha", dir -> {
            LogManager manager = open(dir);
            assertThrows(RuntimeException.class, "arquivo ausente",
                    d -> manager.getOperation(1L, 2L), dir);
            writeJsonl(dir);
            List<Operation> operations = manager.getOperation(1L, 2L);
            assertEquals(0, operations.size(), "arquivo vazio");
        });

        tests.put("29 - linha inválida dentro do intervalo falha sem parcial", dir -> {
            writeJsonl(dir,
                    "{\"id\":1,\"op\":\"verify\"}",
                    "{\"id\":,");
            assertThrows(RuntimeException.class, "linha inválida no intervalo",
                    d -> open(dir).getOperation(1L, 2L), dir);
        });

        tests.put("30 - leitura por intervalo preserva caracteres UTF-8", dir -> {
            writeJsonl(dir,
                    "{\"id\":1,\"op\":\"put\",\"key\":1,\"value\":\"primeiro\"}",
                    "{\"id\":2,\"op\":\"put\",\"key\":2,\"value\":\"ação ✓ 日本\"}");
            List<Operation> operations = open(dir).getOperation(1L, 3L);
            assertEquals(2, operations.size(), "quantidade");
            assertEquals("ação ✓ 日本", operations.get(1).value(), "valor Unicode");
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
