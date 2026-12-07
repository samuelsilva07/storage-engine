package br.com.engine.disk;

import br.com.engine.record.Record;

import java.io.IOException;
import java.util.List;
import java.util.Map;

public interface IDiskManager extends AutoCloseable{
    // File diskFile

    Long put(Record record, Long address) throws IOException;
    String get(Long address) throws IOException;
    boolean delete(Long address) throws IOException;
    Map<Long, Long> makeActiveRecords() throws IOException;
    boolean getMapUpdateStatus();
    int verify(List<Long> corrAddr) throws IOException;     //deve retornar a quantidade de registros corrompidos.
                                                            // Seus endereços ficam no List
}
