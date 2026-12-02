package br.com.engine.log;

import br.com.engine.operation.Operation;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.*;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Stream;

public class LogManager implements ILogManager {
    private String logFileName;
    private int operationCount = 0;

    public LogManager(String logFileName) {
        this.logFileName = logFileName;
    }

    public Operation addOperation(String operationJson) {
        operationCount++;
        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(this.logFileName, true)
        )) {
            writer.write(operationJson.trim());
            writer.newLine();
        } catch (IOException e) {
            System.out.println("ERROR: " + e.getMessage());
            e.printStackTrace();
        }
        return Operation.getFromJson(operationJson);
    }

    // TODO: alterar com o objetivo de reconstruir o arquivo principal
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
            System.out.println("ERROR: " + e.getMessage());
            e.printStackTrace();
        }

        return Operation.getFromJson(operationJson);
    }

    public List<Operation> getOperation(Long id, Long lastId) {
        List<Operation> operations = null;
        try (BufferedReader reader = new BufferedReader(
                new FileReader(this.logFileName)
        )) {
            operations = reader.lines()
                    .skip(id - 1)
                    .limit(lastId - id - 1)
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
