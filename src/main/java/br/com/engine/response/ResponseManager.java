package br.com.engine.response;

import br.com.engine.record.Record;

import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class ResponseManager implements IResponseManager {
    private final String responseFileName;

    // limpa o arquivo de resposta, pra cada execução gerar um arquivo novo
    public ResponseManager(String responseFileName) {
        this.responseFileName = responseFileName;
        try (FileWriter writer = new FileWriter(responseFileName, StandardCharsets.UTF_8, false)) {
            // só abre o arquivo para esvaziá-lo
        } catch (IOException e) {
            System.out.println("ERROR: " + e.getMessage());
        }
    }

    @Override
    public void buildPutResponse(boolean operationSucceed, Long id) {
        if (operationSucceed) addOk(id);
        else addInternalError(id, "put_failed");
    }

    @Override
    public void buildGetResponse(boolean operationSucceed, Long id, String value) {
        if (operationSucceed) addValue(id, value);
        else addNotFound(id);
    }

    @Override
    public void buildDeleteResponse(boolean operationSucceed, Long id) {
        if (operationSucceed) addOk(id);
        else addNotFound(id);
    }

    @Override
    public void buildVerifyResponse(boolean operationSucceed, Long id) {
        if (operationSucceed) addOk(id);
        else addInternalError(id, "verify_failed");
    }

    // {"id": 1, "status": "ok"}  -> put/delete bem-sucedidos
    private void addOk(Long id) {
        writeLine("{\"id\": " + id + ", \"status\": \"ok\"}");
    }

    // {"id": 2, "status": "ok", "value": "abc"}  -> get bem-sucedido
    private void addValue(Long id, String value) {
        writeLine("{\"id\": " + id + ", \"status\": \"ok\", \"value\": " + toJsonString(value) + "}");
    }

    // {"id": 10, "status": "not_found"}  -> get/delete de chave inexistente
    private void addNotFound(Long id) {
        writeLine("{\"id\": " + id + ", \"status\": \"not_found\"}");
    }

    // {"id": 10, "status": "internal_error", "message": "..."}  -> falha explícita (contrato do guia)
    private void addInternalError(Long id, String message) {
        writeLine("{\"id\": " + id + ", \"status\": \"internal_error\", \"message\": " + toJsonString(message) + "}");
    }

    // {"id": 4, "status": "ok", "records": [{"key": 91, "value": "abc"}]}  -> scan
    private void addRecords(Long id, List<Record> records) {
        StringBuilder line = new StringBuilder("{\"id\": " + id + ", \"status\": \"ok\", \"records\": [");
        for (int i = 0; i < records.size(); i++) {
            if (i > 0) line.append(", ");
            Record record = records.get(i);
            line.append("{\"key\": ").append(Long.toUnsignedString(record.key()))
                .append(", \"value\": ").append(toJsonString(record.value())).append("}");
        }
        line.append("]}");
        writeLine(line.toString());
    }

    // adiciona uma linha no fim do arquivo de resposta
    private void writeLine(String line) {
        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(responseFileName, StandardCharsets.UTF_8, true)
        )) {
            writer.write(line);
            writer.newLine();
        } catch (IOException e) {
            System.out.println("ERROR: " + e.getMessage());
        }
    }

    // coloca aspas no valor e trata caracteres especiais (", \, quebras de linha...)
    private String toJsonString(String value) {
        StringBuilder json = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> json.append("\\\"");
                case '\\' -> json.append("\\\\");
                case '\n' -> json.append("\\n");
                case '\r' -> json.append("\\r");
                case '\t' -> json.append("\\t");
                default -> {
                    if (c < 0x20) json.append(String.format("\\u%04x", (int) c));
                    else json.append(c);
                }
            }
        }
        return json.append("\"").toString();
    }
}
