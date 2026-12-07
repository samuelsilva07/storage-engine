package br.com.engine.disk;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static br.com.engine.disk.DiskManagerTest.*;

/**
 * Testes de robustez / estresse do DiskManager. Sem dependências externas.
 * Reaproveita os helpers de DiskManagerTest (mesmo pacote). Rode o main().
 * São mais lentos que os testes unitários porque cada put faz fsync.
 */
public class DiskManagerStressTest {

    // ---------- helpers ----------

    static void writeBytes(Path dir, byte[] bytes, int length) throws IOException {
        Files.write(dataFile(dir).toPath(), Arrays.copyOf(bytes, length));
    }

    /** chave -> valor de todos os registros ativos (como a engine enxerga depois de reiniciar). */
    static Map<Long, String> readAll(DiskManager dm) throws IOException {
        Map<Long, String> all = new HashMap<>();
        for (Map.Entry<Long, Long> e : dm.makeActiveRecords().entrySet()) {
            all.put(e.getKey(), dm.get(e.getValue()));
        }
        return all;
    }

    static String bigValue(long key, int i, int length) {
        return "k" + key + "#" + i + "|" + "x".repeat(length);
    }

    static String randomUnicode(Random r, int maxLen) {
        StringBuilder sb = new StringBuilder();
        int n = r.nextInt(maxLen + 1);
        for (int i = 0; i < n; i++) {
            if (r.nextInt(40) == 0) { sb.append("RECD"); continue; }   // imita o marcador de sincronização
            int cp = switch (r.nextInt(4)) {
                case 0 -> 32 + r.nextInt(95);          // ASCII
                case 1 -> 0xA0 + r.nextInt(0x500);     // latino/grego/cirílico
                case 2 -> 0x4E00 + r.nextInt(0x1000);  // CJK
                default -> 0x1F600 + r.nextInt(80);    // emoji (par substituto em UTF-16)
            };
            sb.appendCodePoint(cp);
        }
        return sb.toString();
    }

    // ---------- testes ----------

    public static void main(String[] args) throws Exception {
        Map<String, TestBody> tests = new LinkedHashMap<>();

        // 1) Compara o DiskManager com um HashMap, imitando o que StorageEngine/MapManager fazem.
        tests.put("aleatório contra modelo (put/delete/get/reabrir/compactação)", dir -> {
            Random rnd = new Random(42);
            Map<Long, String> model = new HashMap<>();
            DiskManager dm = open(dir);
            Map<Long, Long> addr = dm.makeActiveRecords();

            for (int i = 0; i < 700; i++) {
                if (!dm.getMapUpdateStatus()) addr = dm.makeActiveRecords();   // = MapManager.syncIfNeeded
                long key = rnd.nextInt(25);
                int op = rnd.nextInt(10);

                if (op < 5) {                                                  // PUT
                    String v = bigValue(key, i, 20_000 + rnd.nextInt(60_000));
                    long a = dm.put(rec(key, v), addr.get(key));
                    if (!dm.getMapUpdateStatus()) addr = dm.makeActiveRecords();
                    addr.put(key, a);                                          // a engine confia no endereço devolvido
                    model.put(key, v);
                    assertEquals(v, dm.get(a), "get logo após put, op " + i);
                } else if (op < 7) {                                           // DELETE
                    Long a = addr.get(key);
                    if (a == null) {
                        check(!dm.delete(null), "delete(null) deveria ser false, op " + i);
                    } else {
                        check(dm.delete(a), "delete de chave existente, op " + i);
                        if (!dm.getMapUpdateStatus()) addr = dm.makeActiveRecords();
                        addr.remove(key);
                        model.remove(key);
                    }
                } else {                                                       // GET
                    Long a = addr.get(key);
                    assertEquals(model.get(key), a == null ? null : dm.get(a), "get da chave " + key + ", op " + i);
                }

                if (i % 100 == 99) {                                           // reinicia no meio
                    dm.close();
                    dm = open(dir);
                    addr = dm.makeActiveRecords();
                    assertEquals(model.keySet(), addr.keySet(), "chaves após reabrir, op " + i);
                }
            }

            if (!dm.getMapUpdateStatus()) addr = dm.makeActiveRecords();
            for (Map.Entry<Long, String> e : model.entrySet()) {
                assertEquals(e.getValue(), dm.get(addr.get(e.getKey())), "valor final da chave " + e.getKey());
            }
            assertEquals(0, dm.verify(new ArrayList<>()), "verify no final");
            dm.close();
        });

        // 2) Simula queda em QUALQUER byte da gravação.
        tests.put("arquivo cortado em todos os offsets: só as fronteiras abrem; truncate=true recupera", dir -> {
            DiskManager dm = open(dir);
            long a0 = dm.put(rec(1, "um"), null);
            long a1 = dm.put(rec(2, "dois"), null);
            long a2 = dm.put(rec(3, "três-ç"), null);
            long a3 = dm.put(rec(4, ""), null);
            long a4 = dm.put(rec(1, "um-v2"), a0);
            dm.delete(a1);
            dm.close();

            byte[] full = Files.readAllBytes(dataFile(dir).toPath());
            long[] bounds = { a0, a1, a2, a3, a4, full.length };               // registro i = [bounds[i], bounds[i+1])
            long[] keys = { 1, 2, 3, 4, 1 };
            String[] vals = { "um", "dois", "três-ç", "", "um-v2" };
            boolean[] active = { false, false, true, true, true };

            java.io.PrintStream realOut = System.out;
            System.setOut(new java.io.PrintStream(java.io.OutputStream.nullOutputStream()));   // silencia as mensagens de recuperação
            try {
            for (int len = 0; len <= full.length; len++) {
                int complete = 0;
                while (complete < 5 && bounds[complete + 1] <= len) complete++;
                long boundary = bounds[complete];

                Map<Long, String> expected = new HashMap<>();
                for (int i = 0; i < complete; i++) if (active[i]) expected.put(keys[i], vals[i]);

                writeBytes(dir, full, len);
                if (len == boundary) {
                    DiskManager r = open(dir);
                    try {
                        assertEquals(expected, readAll(r), "estado com arquivo de " + len + " bytes");
                    } finally { r.close(); }
                } else {
                    assertThrowsIO("abrir sem truncate com " + len + " bytes", d -> open(d).close(), dir);
                    DiskManager r = new DiskManager(dir.toString(), true);
                    try {
                        assertEquals(boundary, dataFile(dir).length(), "tamanho após recuperar (corte em " + len + ")");
                        assertEquals(expected, readAll(r), "estado recuperado (corte em " + len + ")");
                    } finally { r.close(); }
                }
            }
            } finally { System.setOut(realOut); }
        });

        // 3) Inverte cada byte do arquivo, um por vez.
        tests.put("bit-flip em cada byte: ou detecta, ou devolve o valor certo (nunca um errado em silêncio)", dir -> {
            DiskManager dm = open(dir);
            long aA = dm.put(rec(1, "alpha"), null);
            long aB = dm.put(rec(2, "bravo"), null);
            long aC = dm.put(rec(3, "charlie-valor-maior"), null);
            long aD = dm.put(rec(4, ""), null);
            dm.delete(aB);                                                     // B fica inativo
            dm.close();

            byte[] full = Files.readAllBytes(dataFile(dir).toPath());
            long[] starts = { aA, aB, aC, aD, full.length };
            long[] activeAddr = { aA, aC, aD };
            String[] activeVal = { "alpha", "charlie-valor-maior", "" };

            for (int p = 0; p < full.length; p++) {
                byte[] mutated = full.clone();
                mutated[p] ^= (byte) 0xFF;
                Files.write(dataFile(dir).toPath(), mutated);

                int owner = 0;
                while (starts[owner + 1] <= p) owner++;                        // registro que contém o byte p
                boolean detected = false;

                DiskManager r = null;
                try { r = open(dir); } catch (IOException e) { detected = true; }
                if (r != null) {
                    try {
                        for (int j = 0; j < activeAddr.length; j++) {
                            try {
                                String got = r.get(activeAddr[j]);
                                check(activeVal[j].equals(got),
                                        "byte " + p + ": registro " + j + " voltou '" + got + "' em vez de '" + activeVal[j] + "' sem erro");
                            } catch (IOException e) { detected = true; }
                        }
                        try {
                            if (r.verify(new ArrayList<>()) > 0) detected = true;
                        } catch (IOException e) { detected = true; }
                    } finally { r.close(); }
                }
                if (owner != 1) {                                              // B é inativo: corrupção nele é inofensiva
                    check(detected, "corrupção no byte " + p + " (registro ativo " + owner + ") não foi detectada");
                }
            }
        });

        // 4) O endereço devolvido por put tem que ser o endereço real, mesmo se o put compactou.
        tests.put("endereço devolvido por put é o real, inclusive quando o put compacta", dir -> {
            DiskManager dm = open(dir);
            Map<Long, Long> addr = new HashMap<>();
            for (long k = 0; k < 60; k++) addr.put(k, dm.put(rec(k, bigValue(k, 0, 100_000)), null));

            int compactions = 0;
            for (long k = 0; k < 45; k++) {
                String v = bigValue(k, 1, 100_000);
                long a = dm.put(rec(k, v), addr.get(k));
                if (!dm.getMapUpdateStatus()) compactions++;                   // compactData() zera essa flag
                addr = dm.makeActiveRecords();                                  // verdade tirada do disco
                assertEquals(addr.get(k), a, "endereço devolvido pelo put da chave " + k);
                assertEquals(v, dm.get(a), "valor da chave " + k);
            }
            check(compactions >= 1, "o teste deveria ter provocado ao menos uma compactação");
            assertEquals(0, dm.verify(new ArrayList<>()), "verify");
            dm.close();
        });

        // 5) Compactação realmente devolve espaço.
        tests.put("sobrescrever a mesma chave 150 vezes não faz o arquivo crescer sem limite", dir -> {
            DiskManager dm = open(dir);
            int valueLen = 100_000;
            long limit = DiskManager.COMPACTION_SIZE_THRESHOLD + 2L * (valueLen + DiskManager.HEADER_SIZE);
            long maxSize = 0;
            Long a = null;
            String last = null;
            for (int i = 0; i < 150; i++) {
                last = bigValue(7, i, valueLen);
                a = dm.put(rec(7, last), a);
                maxSize = Math.max(maxSize, dataFile(dir).length());
            }
            check(maxSize <= limit, "arquivo chegou a " + maxSize + " bytes (limite esperado " + limit + ")");
            assertEquals(last, dm.get(a), "último valor");
            dm.close();

            dm = open(dir);
            assertEquals(1, dm.makeActiveRecords().size(), "registros ativos após reabrir");
            assertEquals(last, readAll(dm).get(7L), "valor após reabrir");
            dm.close();
        });

        // 6) Sobra de compactação interrompida.
        tests.put("dataTemp.dat esquecido por uma queda não atrapalha a próxima compactação", dir -> {
            Files.write(new File(dir.toFile(), DiskManager.TEMP_FILE_NAME).toPath(), new byte[] { 1, 2, 3, 4, 5 });

            DiskManager dm = open(dir);
            Map<Long, Long> addr = new HashMap<>();
            for (long k = 0; k < 60; k++) addr.put(k, dm.put(rec(k, bigValue(k, 0, 100_000)), null));
            boolean compacted = false;
            for (long k = 0; k < 30; k++) {
                if (!dm.getMapUpdateStatus()) addr = dm.makeActiveRecords();   // compactação muda os endereços
                check(dm.delete(addr.get(k)), "delete da chave " + k);          // 30 de 60 apagados força compactar
                if (!dm.getMapUpdateStatus()) compacted = true;
            }
            check(compacted, "o teste deveria ter provocado ao menos uma compactação");

            Map<Long, String> all = readAll(dm);
            assertEquals(30, all.size(), "registros ativos");
            assertEquals(bigValue(40, 0, 100_000), all.get(40L), "valor da chave 40");
            check(!new File(dir.toFile(), DiskManager.TEMP_FILE_NAME).exists(), "dataTemp.dat deveria ter sumido");
            dm.close();
        });

        // 7) Falha de compactação não pode transformar um put bem-sucedido em erro.
        tests.put("registro corrompido que impede compactar não faz o put falhar nem perder dados", dir -> {
            DiskManager dm = open(dir);
            Map<Long, Long> addr = new HashMap<>();
            for (long k = 0; k < 60; k++) addr.put(k, dm.put(rec(k, bigValue(k, 0, 100_000)), null));
            flipByte(dir, addr.get(59L) + VALUE_OFFSET + 10);                  // estraga um registro ativo qualquer

            Long a;
            for (long k = 0; k < 30; k++) {
                String v = bigValue(k, 1, 100_000);
                try {
                    a = dm.put(rec(k, v), addr.get(k));
                } catch (IOException e) {
                    throw new AssertionError("put da chave " + k + " lançou " + e.getMessage()
                            + " mesmo com o novo registro já gravado (falha de compactação vazou)");
                }
                addr.put(k, a);
                assertEquals(v, dm.get(a), "valor da chave " + k);
            }
            List<Long> bad = new ArrayList<>();
            assertEquals(1, dm.verify(bad), "verify continua apontando o registro corrompido");
            dm.close();
        });

        // 8) A regra "o mais recente vence" é a que sustenta a ordem nova do put.
        tests.put("duas versões ativas da mesma chave: a mais recente vence ao reabrir", dir -> {
            DiskManager dm = open(dir);
            dm.put(rec(1, "v1"), null);
            dm.put(rec(1, "v2"), null);                                        // sem desativar a anterior (como numa queda)
            dm.put(rec(2, "x"), null);
            dm.put(rec(1, "v3"), null);
            dm.close();

            dm = open(dir);
            Map<Long, String> all = readAll(dm);
            assertEquals("v3", all.get(1L), "chave 1");
            assertEquals("x", all.get(2L), "chave 2");
            assertEquals(2, all.size(), "chaves distintas");
            dm.close();
        });

        // 9) Volume de registros pequenos.
        tests.put("3000 registros pequenos: reabrir, apagar 1/3 e reabrir de novo", dir -> {
            DiskManager dm = open(dir);
            long[] addrs = new long[3000];
            for (int i = 0; i < 3000; i++) addrs[i] = dm.put(rec(i, "v" + i), null);
            dm.close();

            dm = open(dir);
            Map<Long, Long> map = dm.makeActiveRecords();
            assertEquals(3000, map.size(), "registros após reabrir");
            for (int i = 0; i < 3000; i += 3) check(dm.delete(map.get((long) i)), "delete " + i);
            dm.close();

            dm = open(dir);
            Map<Long, String> all = readAll(dm);
            assertEquals(2000, all.size(), "registros após apagar 1/3");
            assertEquals("v1", all.get(1L), "chave 1");
            check(!all.containsKey(0L) && !all.containsKey(2997L), "chaves apagadas não deveriam voltar");
            assertEquals(0, dm.verify(new ArrayList<>()), "verify");
            dm.close();
        });

        // 10) Muitos ciclos abrir/gravar/fechar.
        tests.put("50 ciclos de abrir, gravar e fechar acumulam estado sem perder nada", dir -> {
            for (int cycle = 0; cycle < 50; cycle++) {
                DiskManager dm = open(dir);
                check(dm.makeActiveRecords().size() == cycle, "ciclo " + cycle + ": registros ativos");
                dm.put(rec(cycle, "ciclo-" + cycle), null);
                dm.close();
            }
            DiskManager dm = open(dir);
            Map<Long, String> all = readAll(dm);
            assertEquals(50, all.size(), "registros ao final");
            assertEquals("ciclo-49", all.get(49L), "último");
            dm.close();
        });

        // 11) Texto variado, incluindo o marcador no meio do valor.
        tests.put("textos unicode aleatórios (e valores contendo \"RECD\") fazem ida e volta", dir -> {
            Random rnd = new Random(7);
            Map<Long, String> expected = new HashMap<>();
            DiskManager dm = open(dir);
            Map<Long, Long> addr = new HashMap<>();
            for (int i = 0; i < 300; i++) {
                long key = rnd.nextInt(100);
                String v = randomUnicode(rnd, 400);
                addr.put(key, dm.put(rec(key, v), addr.get(key)));
                expected.put(key, v);
            }
            dm.close();

            dm = open(dir);
            assertEquals(expected, readAll(dm), "valores após reabrir");
            assertEquals(0, dm.verify(new ArrayList<>()), "verify");
            dm.close();
        });

        // 12) Endereços absurdos nunca podem derrubar nem alterar nada.
        tests.put("get/delete com endereços absurdos não lançam, não alteram o arquivo", dir -> {
            DiskManager dm = open(dir);
            long a = dm.put(rec(1, "RECD-dentro-do-valor"), null);
            dm.put(rec(2, "outro"), null);
            long size = dataFile(dir).length();
            byte[] before = Files.readAllBytes(dataFile(dir).toPath());

            long[] bad = { -1, Long.MIN_VALUE, Long.MAX_VALUE, size, size + 1, a + 1, a + 5, a + DiskManager.HEADER_SIZE };
            for (long address : bad) {
                check(dm.get(address) == null, "get(" + address + ") deveria ser null");
                check(!dm.delete(address), "delete(" + address + ") deveria ser false");
            }
            assertEquals("RECD-dentro-do-valor", dm.get(a), "registro intacto");
            dm.close();
            check(Arrays.equals(before, Files.readAllBytes(dataFile(dir).toPath())), "arquivo não deveria mudar");
        });

        // ---------- execução ----------

        int passed = 0, failed = 0;
        for (Map.Entry<String, TestBody> t : tests.entrySet()) {
            Path dir = Files.createTempDirectory("diskmanager-stress");
            long start = System.nanoTime();
            try {
                t.getValue().run(dir);
                System.out.printf("PASS  %s  (%d ms)%n", t.getKey(), (System.nanoTime() - start) / 1_000_000);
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
