package br.com.engine;

import br.com.engine.controller.EngineController;
import br.com.engine.controller.IEngineController;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Scanner;

public class App {
    private static IEngineController controller;

    private static Path getFileName(Scanner scanner) {
        System.out.printf("Informe o caminho do arquivo .jsonl com as operações: ");
        String fileName = scanner.nextLine().trim();
        if (!fileName.endsWith(".jsonl")) {
            System.out.println("Nome do arquivo inválido: informe um arquivo com extensão .jsonl.");
            return null;
        }

        Path path;
        try {
            path = Path.of(fileName).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            System.out.println("Caminho de arquivo inválido: " + e.getMessage());
            return null;
        }
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            System.out.println("Arquivo não encontrado ou sem permissão de leitura: " + path);
            return null;
        }
        return path;
    }

    public static void init() {
        try (Scanner scanner = new Scanner(System.in)) {
            Path operationFile;
            while ((operationFile = getFileName(scanner)) == null);

            try (BufferedReader reader = Files.newBufferedReader(operationFile, StandardCharsets.UTF_8)) {
                try {
                    controller = new EngineController();
                } catch (IOException e) {
                    System.out.println("ERRO ao inicializar os arquivos da engine: " + e.getMessage());
                    return;
                }

                String operation;
                while ((operation = reader.readLine()) != null)
                    controller.runOperation(operation);
                System.out.println("Leitura do arquivo finalizada. O arquivo de responses está localizado em data/engineResponse.jsonl");
            } catch (IOException e) {
                System.out.println("ERRO ao acessar o arquivo de operações: " + e.getMessage());
            }
        } finally {
            System.out.println("Fim da execução da engine.");
        }
    }

}
