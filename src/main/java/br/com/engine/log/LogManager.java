package br.com.engine.log;

import br.com.engine.operation.Operation;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;

public class LogManager implements ILogManager {
    private String logFileName;
    private int operationCount = 0;

    public LogManager(String logFileName) {
        this.logFileName = logFileName;
    }

    private boolean inputIsValid(String operationJson) {
        return operationJson != null && !operationJson.isBlank();
    }

    @Override
    public Operation addOperation(String operationJson) throws IOException {
        if (!inputIsValid(operationJson)) {
            throw new IllegalArgumentException("operação não possui formato válido");
        }

        String normalizedJson = operationJson.trim();
        Operation operation = Operation.getFromJson(normalizedJson);
        try (var writer = Files.newBufferedWriter(
                Path.of(logFileName),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
        )) {
            writer.write(normalizedJson);
            writer.newLine();
        }
        operationCount++;
        return operation;
    }

    @Override
    public Operation getOperation(Long id) {
        String operationJson = null;
        try (BufferedReader reader = new BufferedReader(
                new FileReader(this.logFileName, StandardCharsets.UTF_8)
        )) {
            operationJson = reader.lines()
                    .skip(id - 1)
                    .findFirst()
                    .get();
        } catch (IOException e) {
            System.out.println("ERRO: " + e.getMessage());
            e.printStackTrace();
        }

        return Operation.getFromJson(operationJson);
    }

    @Override
    public List<Operation> getOperation(Long id, Long lastId) {
        List<Operation> operations = null;
        try (BufferedReader reader = new BufferedReader(
                new FileReader(this.logFileName)
        )) {
            operations = reader.lines()
                    .skip(id - 1)
                    .limit(lastId - id)
                    .map(operation ->
                            Operation.getFromJson(operation))
                    .toList();
        } catch (IOException e) {
            System.out.println("ERROR: " + e.getMessage());
            e.printStackTrace();
        }
        return operations;
    }
/*
    public void removeOldestOperation() {
        operationCount--;
        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(this.logFileName, true)
        )) {
            TODO: implementar método na etapa 2
        } catch (IOException e) {
            System.out.println("ERROR: " + e.getMessage());
            e.printStackTrace();
        }
    }
*/
}
