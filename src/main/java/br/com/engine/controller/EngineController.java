package br.com.engine.controller;

import br.com.engine.engine.IStorageEngine;
import br.com.engine.engine.StorageEngine;
import br.com.engine.log.ILogManager;
import br.com.engine.log.LogManager;
import br.com.engine.operation.Operation;
import br.com.engine.response.IResponseManager;
import br.com.engine.response.ResponseManager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class EngineController implements IEngineController {
    private final ILogManager logManager;
    private final IStorageEngine storageEngine;
    private final IResponseManager responseManager;
    public boolean operationSucceed;

    public EngineController() throws IOException {
        Files.createDirectories(Path.of("data"));
        this.logManager = new LogManager("data/engineLog.jsonl");
        this.storageEngine = new StorageEngine();
        this.responseManager = new ResponseManager("data/engineResponse.jsonl");
    }

    @Override
    public void runOperation(String fileOperation) {
        try {
            operationSucceed = false;
            Operation operation = logManager.addOperation(fileOperation);
            execute(operation);
        } catch (IOException e) {
            throw new UncheckedIOException("Falha ao registrar operação", e);
        } catch (IllegalArgumentException e) {
            System.out.println("ERRO: " + e.getMessage());
            operationSucceed = false;
        }
    }

    private void execute(Operation operation) {
        switch (operation.type()) {
            case "put" -> {
                operationSucceed = storageEngine.put(operation.key(), operation.value());
                responseManager.buildPutResponse(operationSucceed, operation.id());
            } case "get" -> {
                String value = storageEngine.get(operation.key());
                operationSucceed = (value != null);
                responseManager.buildGetResponse(operationSucceed, operation.id(), value);
            } case "delete" -> {
                operationSucceed = storageEngine.delete(operation.key());
                responseManager.buildDeleteResponse(operationSucceed, operation.id());
            } case "verify" -> {
                operationSucceed = storageEngine.verify();
                responseManager.buildVerifyResponse(operationSucceed, operation.id());
            }
        }
    }
}