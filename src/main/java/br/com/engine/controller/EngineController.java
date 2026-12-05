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
    public boolean operationSucceed;

    public EngineController() throws IOException {
        Files.createDirectories(Path.of("data"));
        this.logManager = new LogManager("data/engineLog.jsonl");
        this.storageEngine = new StorageEngine();
        this.responseManager = new ResponseManager("data/engineResponse.jsonl");
    }

    @Override
    public void runOperation(String fileOperation) {
        operationSucceed = false;
        Operation operation = logManager.addOperation(fileOperation);
        execute(operation);
    }

    private void execute(Operation operation) {
        switch (operation.type()) {
            case "put"      -> {
                operationSucceed = storageEngine.put(operation.key(), operation.value()));
                buildPutResponse(operation.id());
            }
            case "get"      -> {
                String value = storageEngine.get(operation.key());
                operationSucceed = (value == null);
                buildGetResponse(operation.id(), value);
            }
            case "delete"   -> {
                operationSucceed = storageEngine.delete(operation.key());
                buildPutResponse(operation.id()); }
            case "verify"   -> {
                operationSucceed = storageEngine.verify();
                buildVerifyResponse(operation.id());
            }
        }
        return false;
    }

    private void buildPutResponse(Long id) {
        if (operationSucceed) responseManager.addOk(id);
        else responseManager.addInternalError(id);
    }

    private void buildGetResponse(Long id, String value) {
        if (operationSucceed) responseManager.addValue(id, value);
        else responseManager.addNotFound(id);
    }

    private void buildDeleteResponse(Long id) {
        if (operationSucceed) responseManager.addOk(id);
        else responseManager.addNotFound(id);
    }
}