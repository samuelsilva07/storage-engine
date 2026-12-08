package br.com.engine.log;

import br.com.engine.operation.Operation;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSyntaxException;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Stream;

public class LogManager implements ILogManager {
    private String logFileName;
    private int operationCount = 0;

    public LogManager(String logFileName) {
        this.logFileName = logFileName;
    }

    private boolean inputIsValid(String operationJson) {
        return (operationJson != null || !operationJson.isBlank() || !operationJson.isEmpty());
    }

    @Override
    public Operation addOperation(String operationJson) throws IllegalArgumentException {
        if (!inputIsValid(operationJson)) throw new IllegalArgumentException("operação não pode ser nula");
        operationCount++;
        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(this.logFileName, true)
        )) {
            writer.write(operationJson.trim());
            writer.newLine();
            return Operation.getFromJson(operationJson);
        } catch (IOException e) {
            System.out.println("ERRO: " + e.getMessage());
            e.printStackTrace();
        } catch (IllegalArgumentException i) {
            System.out.println("ERRO: " + i.getMessage());
        } catch (JsonParseException j) {
            System.out.println("ERRO: " + j.getMessage());
        }
        return null;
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
