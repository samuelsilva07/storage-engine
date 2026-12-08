package br.com.engine.log;

import br.com.engine.operation.Operation;

import java.io.IOException;
import java.util.List;

public interface ILogManager {
    // File logFile

    Operation addOperation(String operationJson) throws IOException;
    Operation getOperation(Long id);
    List<Operation> getOperation(Long id, Long lastId);
    // void removeOldestOperation(); TODO: implementar na etapa 2
}
