package br.com.engine.disk;

import br.com.engine.record.Record;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Testes sem dependências externas. Rode o main() (IntelliJ: seta verde ao lado do main).
 * Cada teste usa um diretório temporário novo, apagado no final.
 */
public class DiskManagerTest {

    static final String DATA_FILE = "engineRecords.dat";   // mesmo nome usado no construtor do DiskManager
    // Layout do header: sync(0-3) | status(4) | key(5-12) | valueSize(13-16) | crc | valor
    static final int SYNC_OFFSET = 0;
    static final int KEY_OFFSET = 5;
    static final int VALUE_OFFSET = DiskManager.HEADER_SIZE;   // acompanha o tamanho do header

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

    static void assertThrowsIO(String message, TestBody body, Path dir) {
        try {
            body.run(dir);
        } catch (IOException expected) {
            return;
        } catch (Exception other) {
            throw new AssertionError(message + " -> lançou " + other.getClass().getSimpleName() + " em vez de IOException");
        }
        throw new AssertionError(message + " -> nenhuma exceção foi lançada");
    }

    // ---------- helpers ----------

    static Record rec(long key, String value) {
        return Record.buildRecord(key, value);
    }

    static DiskManager open(Path dir) throws IOException {
        return new DiskManager(dir.toString());
    }

    static File dataFile(Path dir) {
        return new File(dir.toFile(), DATA_FILE);
    }

    static void appendBytes(Path dir, byte[] bytes) throws IOException {
        try (RandomAccessFile f = new RandomAccessFile(dataFile(dir), "rw")) {
            f.seek(f.length());
            f.write(bytes);
        }
    }

    static void flipByte(Path dir, long position) throws IOException {
        try (RandomAccessFile f = new RandomAccessFile(new File(dir.toFile(), DATA_FILE), "rw")) {
            f.seek(position);
            int b = f.readUnsignedByte();
            f.seek(position);
            f.writeByte(b ^ 0xFF);
        }
    }

    static void deleteRecursively(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }
    // Simula queda entre "gravar registro novo" e "invalidar o antigo":
    // put com address null grava o novo e não invalida nada.
    static long[] createDuplicatedKey(Path dir) throws IOException {
        DiskManager dm = open(dir);
        long oldAddr = dm.put(rec(1, "v1"), null);
        long newAddr = dm.put(rec(1, "v2"), null);
        dm.close();
        return new long[] { oldAddr, newAddr };
    }
    // ---------- testes ----------

    public static void main(String[] args) throws Exception {
        Map<String, TestBody> tests = new LinkedHashMap<>();

        tests.put("put e get devolvem o mesmo valor", dir -> {
            DiskManager dm = open(dir);
            long a = dm.put(rec(1, "abc"), null);
            assertEquals("abc", dm.get(a), "get");
            dm.close();
        });

        tests.put("get com endereço inválido devolve null", dir -> {
            DiskManager dm = open(dir);
            check(dm.get(null) == null, "get(null) deveria ser null");
            check(dm.get(123456L) == null, "get(endereço inexistente) deveria ser null");
            dm.close();
        });

        tests.put("sobrescrever substitui o valor", dir -> {
            DiskManager dm = open(dir);
            long a1 = dm.put(rec(1, "antigo"), null);
            long a2 = dm.put(rec(1, "novo"), a1);
            assertEquals("novo", dm.get(a2), "valor novo");
            check(dm.get(a1) == null, "registro antigo deveria estar inativo");
            assertEquals(1, dm.makeActiveRecords().size(), "registros ativos");
            dm.close();
        });

        tests.put("delete faz o get devolver null", dir -> {
            DiskManager dm = open(dir);
            long a = dm.put(rec(1, "abc"), null);
            check(dm.delete(a), "primeiro delete deveria devolver true");
            check(dm.get(a) == null, "get depois do delete deveria ser null");
            dm.close();
        });

        tests.put("delete duas vezes devolve false na segunda", dir -> {
            DiskManager dm = open(dir);
            long a = dm.put(rec(1, "abc"), null);
            check(dm.delete(a), "primeiro delete");
            check(!dm.delete(a), "segundo delete deveria ser false");
            check(!dm.delete(null), "delete(null) deveria ser false");
            dm.close();
        });

        tests.put("reinserir chave removida", dir -> {
            DiskManager dm = open(dir);
            long a1 = dm.put(rec(1, "um"), null);
            dm.delete(a1);
            long a2 = dm.put(rec(1, "dois"), null);
            assertEquals("dois", dm.get(a2), "valor reinserido");
            dm.close();
        });

        tests.put("dados sobrevivem a reiniciar", dir -> {
            DiskManager dm = open(dir);
            dm.put(rec(1, "um"), null);
            long a2 = dm.put(rec(2, "dois"), null);
            dm.put(rec(3, "tres"), null);
            dm.delete(a2);
            dm.close();

            dm = open(dir);
            Map<Long, Long> map = dm.makeActiveRecords();
            assertEquals(2, map.size(), "registros ativos após reabrir");
            assertEquals("um", dm.get(map.get(1L)), "chave 1");
            assertEquals("tres", dm.get(map.get(3L)), "chave 3");
            check(!map.containsKey(2L), "chave 2 foi removida");
            dm.close();
        });

        tests.put("acentos, unicode e valor vazio", dir -> {
            DiskManager dm = open(dir);
            long a = dm.put(rec(1, "ação ✓ 日本"), null);
            long b = dm.put(rec(2, ""), null);
            long c = dm.put(rec(3, "depois"), null);   // prova que o tamanho em bytes está certo
            assertEquals("ação ✓ 日本", dm.get(a), "unicode");
            assertEquals("", dm.get(b), "vazio");
            assertEquals("depois", dm.get(c), "registro seguinte");
            dm.close();

            dm = open(dir);                            // arquivo continua legível
            assertEquals(3, dm.makeActiveRecords().size(), "registros após reabrir");
            dm.close();
        });

        tests.put("chave acima de 2^63 (uint64)", dir -> {
            long big = Long.parseUnsignedLong("18446744073709551615");
            DiskManager dm = open(dir);
            dm.put(rec(big, "max"), null);
            dm.close();

            dm = open(dir);
            Map<Long, Long> map = dm.makeActiveRecords();
            assertEquals("max", dm.get(map.get(big)), "valor da chave máxima");
            dm.close();
        });

        tests.put("valor grande (1 MB)", dir -> {
            String big = "x".repeat(1_000_000);
            DiskManager dm = open(dir);
            long a = dm.put(rec(1, big), null);
            check(big.equals(dm.get(a)), "valor de 1 MB deveria voltar igual");
            dm.close();
        });

        tests.put("verify em arquivo saudável devolve 0", dir -> {
            DiskManager dm = open(dir);
            dm.put(rec(1, "a"), null);
            dm.put(rec(2, "b"), null);
            List<Long> bad = new ArrayList<>();
            assertEquals(0, dm.verify(bad), "corrupções");
            check(bad.isEmpty(), "lista de endereços deveria estar vazia");
            dm.close();
        });

        tests.put("byte do valor corrompido é detectado", dir -> {
            DiskManager dm = open(dir);
            long a = dm.put(rec(1, "abcdef"), null);
            dm.close();
            flipByte(dir, a + VALUE_OFFSET);

            DiskManager reopened = open(dir);          // construtor só olha headers, então abre
            try {
                assertThrowsIO("get em valor corrompido", d -> reopened.get(a), dir);
                List<Long> bad = new ArrayList<>();
                assertEquals(1, reopened.verify(bad), "verify");
                assertEquals(a, bad.get(0), "endereço reportado");
            } finally {
                reopened.close();
            }
        });

        tests.put("byte da chave corrompido é detectado", dir -> {
            DiskManager dm = open(dir);
            long a = dm.put(rec(1, "abcdef"), null);
            dm.close();
            flipByte(dir, a + KEY_OFFSET);

            DiskManager reopened = open(dir);
            try {
                assertThrowsIO("get com chave corrompida", d -> reopened.get(a), dir);
                assertEquals(1, reopened.verify(new ArrayList<>()), "verify");
            } finally {
                reopened.close();
            }
        });

        tests.put("marcador de sincronização corrompido falha ao abrir", dir -> {
            DiskManager dm = open(dir);
            dm.put(rec(1, "abc"), null);
            dm.close();
            flipByte(dir, SYNC_OFFSET);
            assertThrowsIO("abrir arquivo com sync corrompido", d -> open(d).close(), dir);
        });

        tests.put("arquivo truncado falha ao abrir", dir -> {
            DiskManager dm = open(dir);
            dm.put(rec(1, "abcdef"), null);
            dm.close();
            try (RandomAccessFile f = new RandomAccessFile(new File(dir.toFile(), DATA_FILE), "rw")) {
                f.setLength(f.length() - 3);
            }
            assertThrowsIO("abrir arquivo truncado", d -> open(d).close(), dir);
        });

        tests.put("compactação mantém os registros restantes legíveis", dir -> {
            String value = "v".repeat(100_000);        // 60 registros ≈ 6 MB, acima do limite de 4 MB
            DiskManager dm = open(dir);
            for (long k = 0; k < 60; k++) {
                dm.put(rec(k, value + k), null);
            }
            Map<Long, Long> map = dm.makeActiveRecords();

            // apaga as 20 primeiras; em algum momento passa de 25% de lixo e compacta
            for (long k = 0; k < 20; k++) {
                check(dm.delete(map.get(k)), "delete da chave " + k);
                if (!dm.getMapUpdateStatus()) {         // compactação mudou os endereços
                    map = dm.makeActiveRecords();
                } else {
                    map.remove(k);                      // sem compactação: só tira a chave apagada
                }
            }

            assertEquals(40, map.size(), "registros ativos");
            for (long k = 20; k < 60; k++) {
                assertEquals(value + k, dm.get(map.get(k)), "valor da chave " + k);
            }
            assertEquals(0, dm.verify(new ArrayList<>()), "verify após compactar");
            dm.close();
        });

        tests.put("truncate: put interrompido no meio do valor perde só o último registro", dir -> {
            DiskManager dm = open(dir);
            long a1 = dm.put(rec(1, "primeiro"), null);
            long a2 = dm.put(rec(2, "segundo"), null);
            dm.close();

            try (RandomAccessFile f = new RandomAccessFile(dataFile(dir), "rw")) {
                f.setLength(f.length() - 3);                 // simula put interrompido
            }

            DiskManager recovered = new DiskManager(dir.toString(), true);
            try {
                assertEquals(a2, dataFile(dir).length(), "arquivo deveria terminar onde o registro 2 começava");
                Map<Long, Long> map = recovered.makeActiveRecords();
                assertEquals(1, map.size(), "registros ativos");
                assertEquals("primeiro", recovered.get(a1), "registro anterior intacto");
                check(!map.containsKey(2L), "registro interrompido deveria ter sumido");
            } finally {
                recovered.close();
            }
        });

        tests.put("truncate: lixo no final é removido e os registros válidos ficam", dir -> {
            DiskManager dm = open(dir);
            long a1 = dm.put(rec(1, "um"), null);
            dm.put(rec(2, "dois"), null);
            dm.close();
            long validLength = dataFile(dir).length();

            appendBytes(dir, new byte[] { 1, 2, 3, 4, 5, 6, 7 });   // menor que um header
            assertEquals(validLength + 7, dataFile(dir).length(), "lixo foi anexado");

            DiskManager recovered = new DiskManager(dir.toString(), true);
            try {
                assertEquals(validLength, dataFile(dir).length(), "lixo deveria ter sido cortado");
                assertEquals(2, recovered.makeActiveRecords().size(), "registros ativos");
                assertEquals("um", recovered.get(a1), "registro 1");
            } finally {
                recovered.close();
            }
        });

        tests.put("truncate: arquivo saudável não é alterado", dir -> {
            DiskManager dm = open(dir);
            dm.put(rec(1, "abc"), null);
            dm.close();
            long before = dataFile(dir).length();

            DiskManager reopened = new DiskManager(dir.toString(), true);
            reopened.close();

            assertEquals(before, dataFile(dir).length(), "tamanho do arquivo");
        });

        tests.put("truncate: depois de recuperar, dá pra gravar e reabrir sem a flag", dir -> {
            DiskManager dm = open(dir);
            dm.put(rec(1, "um"), null);
            dm.close();
            long validLength = dataFile(dir).length();
            appendBytes(dir, new byte[] { 9, 9, 9 });

            DiskManager recovered = new DiskManager(dir.toString(), true);
            long a2 = recovered.put(rec(2, "dois"), null);
            assertEquals(validLength, a2, "novo registro deveria começar no fim do trecho válido");
            assertEquals("dois", recovered.get(a2), "registro novo");
            recovered.close();

            DiskManager plain = open(dir);                  // não pode mais lançar
            try {
                assertEquals(2, plain.makeActiveRecords().size(), "registros após reabrir");
                assertEquals(0, plain.verify(new ArrayList<>()), "verify");
            } finally {
                plain.close();
            }
        });

        tests.put("truncate: corrupção no meio descarta também os registros bons depois dela", dir -> {
            DiskManager dm = open(dir);
            long a1 = dm.put(rec(1, "um"), null);
            long a2 = dm.put(rec(2, "dois"), null);
            dm.put(rec(3, "tres"), null);
            dm.close();
            flipByte(dir, a2 + SYNC_OFFSET);                // estraga o header do registro 2

            DiskManager recovered = new DiskManager(dir.toString(), true);
            try {
                assertEquals(a2, dataFile(dir).length(), "corta a partir do header estragado");
                Map<Long, Long> map = recovered.makeActiveRecords();
                assertEquals(1, map.size(), "só o registro antes da corrupção sobrevive");
                assertEquals("um", recovered.get(a1), "registro 1");
            } finally {
                recovered.close();
            }
        });

        tests.put("chave duplicada por queda: só a versão mais recente fica ativa", dir -> {
            long[] addr = createDuplicatedKey(dir);

            DiskManager dm = open(dir);
            try {
                check(!dm.getMapUpdateStatus(), "mapa ainda não foi entregue ao engine depois de abrir");
                Map<Long, Long> map = dm.makeActiveRecords();
                check(dm.getMapUpdateStatus(), "mapa deveria estar atualizado depois de makeActiveRecords");
                assertEquals(1, map.size(), "registros ativos");
                assertEquals(addr[1], map.get(1L), "endereço da versão mais recente");
                check(dm.get(addr[0]) == null, "versão antiga deveria ter sido invalidada");
                assertEquals("v2", dm.get(addr[1]), "versão nova");
            } finally {
                dm.close();
            }
        });

        tests.put("chave removida não ressuscita depois de queda e reabertura", dir -> {
            long[] addr = createDuplicatedKey(dir);

            DiskManager dm = open(dir);
            Map<Long, Long> map = dm.makeActiveRecords();
            check(dm.delete(map.get(1L)), "delete da versão mais recente");
            dm.close();

            DiskManager reopened = open(dir);
            try {
                check(reopened.makeActiveRecords().isEmpty(), "a chave não deveria voltar");
                check(reopened.get(addr[0]) == null, "versão antiga continua inativa");
                check(reopened.get(addr[1]) == null, "versão nova continua apagada");
            } finally {
                reopened.close();
            }
        });

        // ---------- execução ----------

        int passed = 0, failed = 0;
        for (Map.Entry<String, TestBody> t : tests.entrySet()) {
            Path dir = Files.createTempDirectory("diskmanager-test");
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
