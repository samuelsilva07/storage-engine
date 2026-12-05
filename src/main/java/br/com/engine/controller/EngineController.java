package br.com.engine.controller;

import br.com.engine.engine.IStorageEngine;
import br.com.engine.engine.StorageEngine;
import br.com.engine.log.ILogManager;
import br.com.engine.log.LogManager;
import br.com.engine.operation.Operation;
import br.com.engine.response.IResponseManager;
import br.com.engine.response.ResponseManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class EngineController implements IEngineController {
    private ILogManager logManager;
    private IStorageEngine storageEngine;
    private IResponseManager responseManager;

    public EngineController() throws IOException {
        Files.createDirectories(Path.of("data"));
        this.logManager = new LogManager("data/engineLog.jsonl");
        this.storageEngine = new StorageEngine();
        this.responseManager = new ResponseManager("data/engineResponse.jsonl");
    }

    @Override
    public void runOperation(String fileOperation) {
        Operation operation = logManager.addOperation(fileOperation);
        if (execute(operation)) buildSucessResponse(operation.type(), operation.id(), operation.value());
        else buildErrorResponse(operation.type(), operation.id());
    }

    private boolean execute(Operation operation) {
        switch (operation.type()) {
            case "put"      -> { return storageEngine.put(operation.key(), operation.value()); }
            case "get"      -> { return storageEngine.get(operation.key()); }
            case "delete"   -> { return storageEngine.delete(operation.key()); }
            case "verify"   -> { return storageEngine.verify(); }
        }
        return false;
    }

    private void buildSucessResponse(String type, Long id, String value) {
        if (type.equals("get")) responseManager.addValue(id, value);
        else responseManager.addOk(id);
    }

    private void buildErrorResponse(String type, Long id) {
        if (type.equals("put")) responseManager.addInternalError(id);
        else responseManager.addNotFound(id);
    }
}