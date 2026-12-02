package br.com.engine.engine;

import java.util.Map;

public interface IStorageEngine {

    /**
     * Fluxo para put:
        1 - Engine recebe uma operação do arquivo JSON Lines e converte-a para um objeto JSON
        2 - LogManager adiciona a operação no histórico
        3 - MapManager fornece o endereço do registro ou nulo, se não existe nenhum endereço associado à chave informada
        4 - Engine cria o Record adicionado na operação
        5 - DiskManager adiciona o Record criado no arquivo de registros e retorna o seu endereço no arquivo
        6 - MapManager adiciona o par chave-endereço na tabela hash
        7 - Engine gera a resposta correta para o usuário, conforme os passos anteriores e os dados necessários
    */
    void put(String fileOperation);

    /**
     * Fluxo para get:
        1 - Engine recebe uma operação do arquivo JSON Lines e converte-a para um objeto JSON
        2 - LogManager adiciona a operação no histórico
        3 - MapManager fornece o endereço do registro ou nulo, se não existe nenhum endereço associado à chave informada
        4 - DiskManager obtém o Record localizado no endereço correspondente
        5 - Engine gera a resposta correta para o usuário, conforme os passos anteriores e os dados necessários
    */
    void get(String fileOperation);

    /**
     *  Fluxo para delete:
        1 - Engine recebe uma operação do arquivo JSON Lines e converte-a para um objeto JSON
        2 - LogManager adiciona a operação no histórico
        3 - MapManager fornece o endereço do registro ou nulo, se não existe nenhum endereço associado à chave informada
        4 - DiskManager marca o registro localizado no endereço fornecido como inativo no arquivo
        5 - MapManager retira o endereço correspondente ao registro da tabela hash, segundo a sua chave
        6 - Engine gera a resposta correta para o usuário, conforme os passos anteriores e os dados necessários
    */
    void delete(String fileOperation);

    void verify();

    Map<String, Object> buildJSON(String fileOperation);
}
