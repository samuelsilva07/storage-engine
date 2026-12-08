package br.com.engine.map;

import br.com.engine.disk.DiskManager;
import br.com.engine.disk.IDiskManager;
import br.com.engine.exception.AddressNotFoundException;
import br.com.engine.record.Record;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Testes sem dependências externas, no mesmo formato do DiskManagerTest.
 * Rode o main() (IntelliJ: seta verde ao lado do main).
 * A maioria dos testes usa um DiskManager falso, para controlar o que o disco devolve.
 */
public class MapManagerTest {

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

    static void assertThrowsNotFound(String message, Runnable body) {
        try {
            body.run();
        } catch (AddressNotFoundException expected) {
            return;
        } catch (Exception other) {
            throw new AssertionError(message + " -> lançou " + other.getClass().getSimpleName()
                    + " em vez de AddressNotFoundException");
        }
        throw new AssertionError(message + " -> nenhuma exceção foi lançada");
    }

    // ---------- helpers ----------

    // DiskManager falso: devolve o mapa que o teste definir e permite simular uma compactação
    static class FakeDiskManager implements IDiskManager {
        Map<Long, Long> activeRecords = new HashMap<>();
        boolean mapUpToDate = false;
        int loads = 0;

        // simula a compactação: os endereços mudam e o mapa da RAM fica desatualizado
        void compact(Map<Long, Long> newAddresses) {
            activeRecords = new HashMap<>(newAddresses);
            mapUpToDate = false;
        }

        @Override public Map<Long, Long> makeActiveRecords() {
            loads++;
            mapUpToDate = true;
            return new HashMap<>(activeRecords);
        }
        @Override public boolean getMapUpdateStatus() { return mapUpToDate; }
        @Override public Long put(Record record, Long address) { throw new UnsupportedOperationException(); }
        @Override public String get(Long address) { throw new UnsupportedOperationException(); }
        @Override public boolean delete(Long address) { throw new UnsupportedOperationException(); }
        @Override public int verify(List<Long> corrAddr) { throw new UnsupportedOperationException(); }
        @Override public void close() { }
    }

    static MapManager emptyMap() throws Exception {
        return new MapManager(new FakeDiskManager());
    }

    static void deleteRecursively(Path dir) throws Exception {
        try (Stream<Path> s = Files.walk(dir)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    // ---------- testes ----------

    public static void main(String[] args) throws Exception {
        Map<String, TestBody> tests = new LinkedHashMap<>();

        tests.put("engine vazia começa sem endereços", dir -> {
            MapManager map = emptyMap();
            assertEquals(0, map.size(), "tamanho");
            check(!map.containsAddress(1L), "containsAddress deveria ser false");
            check(map.getAddressList().isEmpty(), "getAddressList deveria ser vazia");
        });

        tests.put("putAddress e getAddress devolvem o mesmo endereço", dir -> {
            MapManager map = emptyMap();
            map.putAddress(1L, 100L);
            assertEquals(100L, map.getAddress(1L), "endereço da chave 1");
            check(map.containsAddress(1L), "containsAddress deveria ser true");
        });

        tests.put("getAddress de chave inexistente lança AddressNotFoundException", dir -> {
            MapManager map = emptyMap();
            map.putAddress(1L, 100L);
            assertThrowsNotFound("chave 2", () -> map.getAddress(2L));
        });

        tests.put("putAddress na mesma chave substitui o endereço", dir -> {
            MapManager map = emptyMap();
            map.putAddress(1L, 100L);
            map.putAddress(1L, 200L);
            assertEquals(200L, map.getAddress(1L), "endereço novo");
            assertEquals(1, map.size(), "continua com uma chave só");
        });

        tests.put("removeAddress tira a chave da tabela", dir -> {
            MapManager map = emptyMap();
            map.putAddress(1L, 100L);
            map.putAddress(2L, 200L);
            map.removeAddress(1L);
            check(!map.containsAddress(1L), "chave 1 deveria ter saído");
            assertThrowsNotFound("getAddress da chave removida", () -> map.getAddress(1L));
            assertEquals(200L, map.getAddress(2L), "chave 2 continua");
        });

        tests.put("removeAddress de chave inexistente não lança exceção", dir -> {
            MapManager map = emptyMap();
            map.removeAddress(99L);
            assertEquals(0, map.size(), "tamanho");
        });

        tests.put("getAddressList devolve todos os endereços", dir -> {
            MapManager map = emptyMap();
            map.putAddress(1L, 100L);
            map.putAddress(2L, 200L);
            map.putAddress(3L, 300L);
            List<Long> list = new ArrayList<>(map.getAddressList());
            list.sort(null);
            assertEquals(List.of(100L, 200L, 300L), list, "endereços");
        });

        tests.put("getAddressList fica vazia depois de remover tudo", dir -> {
            MapManager map = emptyMap();
            map.putAddress(1L, 100L);
            map.removeAddress(1L);
            check(map.getAddressList().isEmpty(), "lista deveria ser vazia");
        });

        tests.put("construtor carrega os registros ativos do disco", dir -> {
            FakeDiskManager disk = new FakeDiskManager();
            disk.activeRecords.put(10L, 0L);
            disk.activeRecords.put(20L, 50L);
            MapManager map = new MapManager(disk);
            assertEquals(2, map.size(), "tamanho");
            assertEquals(0L, map.getAddress(10L), "chave 10");
            assertEquals(50L, map.getAddress(20L), "chave 20");
        });

        tests.put("tabela é recarregada depois de uma compactação", dir -> {
            FakeDiskManager disk = new FakeDiskManager();
            disk.activeRecords.put(1L, 500L);
            MapManager map = new MapManager(disk);
            assertEquals(500L, map.getAddress(1L), "antes da compactação");

            disk.compact(Map.of(1L, 0L));
            assertEquals(0L, map.getAddress(1L), "depois da compactação");
            assertEquals(2, disk.loads, "deveria ter recarregado uma vez");
        });

        tests.put("tabela não é recarregada sem necessidade", dir -> {
            FakeDiskManager disk = new FakeDiskManager();
            MapManager map = new MapManager(disk);
            map.putAddress(1L, 100L);
            map.getAddress(1L);
            map.containsAddress(1L);
            map.getAddressList();
            map.removeAddress(1L);
            assertEquals(1, disk.loads, "só a carga inicial");
        });

        tests.put("setAddressMap com null deixa a tabela vazia", dir -> {
            MapManager map = emptyMap();
            map.putAddress(1L, 100L);
            map.setAddressMap(null);
            assertEquals(0, map.size(), "tamanho");
        });

        tests.put("com o DiskManager real, a tabela é reconstruída ao reiniciar", dir -> {
            DiskManager disk = new DiskManager(dir.toString());
            MapManager map = new MapManager(disk);
            for (long key = 1; key <= 3; key++) {
                map.putAddress(key, disk.put(Record.buildRecord(key, "v" + key), null));
            }
            map.putAddress(2L, disk.put(Record.buildRecord(2L, "novo"), map.getAddress(2L)));
            disk.delete(map.getAddress(1L));
            map.removeAddress(1L);
            disk.close();

            DiskManager reopened = new DiskManager(dir.toString());
            try {
                MapManager rebuilt = new MapManager(reopened);
                assertEquals(2, rebuilt.size(), "tamanho depois de reiniciar");
                assertEquals("novo", reopened.get(rebuilt.getAddress(2L)), "chave 2");
                assertEquals("v3", reopened.get(rebuilt.getAddress(3L)), "chave 3");
                check(!rebuilt.containsAddress(1L), "chave 1 foi removida");
            } finally {
                reopened.close();
            }
        });

        // ---------- execução ----------

        int passed = 0, failed = 0;
        for (Map.Entry<String, TestBody> t : tests.entrySet()) {
            Path dir = Files.createTempDirectory("mapmanager-test");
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
