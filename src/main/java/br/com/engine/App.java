package br.com.engine;

import br.com.engine.controller.EngineController;
import br.com.engine.controller.IEngineController;

import java.io.*;
import java.util.Scanner;

public class App {
    private static IEngineController controller;
    public static String operationFileName;

    private static boolean getFileName() {
        String fileName;
        try (Scanner scanner = new Scanner(System.in)) {
            System.out.printf("Informe o nome do arquivo .jsonl com as operações: ");
            fileName = scanner.nextLine();
            if (fileName.contains(".jsonl")) {
                operationFileName = fileName;
                return true;
            } else {
                System.out.println("Nome do arquivo inválido.");
                return false;
            }
        }
    }

    public static void init() {
        while (!getFileName());
        String operation;
        try (BufferedReader reader = new BufferedReader(
                new FileReader(operationFileName)
        )){
            controller = new EngineController();
            while ((operation = reader.readLine()) != null)
                controller.runOperation(operation);
            System.out.println("Leitura do arquivo finalizada.");
        } catch (IOException e) {
            System.out.println("ERRO: " + e.getMessage());
        } finally {
            System.out.println("Fim da execução da engine.");
        }
    }

}
