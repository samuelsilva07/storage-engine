package br.com.engine.engine;

public interface IStorageEngine<T> {
    /* Fluxo para put:
        1 - Engine recebe uma operação do arquivo JSON Lines
        2 - LogManager adiciona a operação no histórico e cria o Record
        3 - DiskManager adiciona o Record criado no arquivo de registros
        4 - Após a criação, a engine gera a resposta correta para o usuário, de acordo com os passos anteriores
    */
    void put(String operationJson);

    /* Fluxo para get:
        1 - Engine recebe uma operação do arquivo JSON Lines
        2 - LogManager adiciona a operação no histórico
        3 - DiskManager obtém o registro com a chave correspondente
        4 - A engine gera a resposta correta para o usuário, de acordo com os passos anteriores
    */
    void get(String operationJson);

    /* Fluxo para get:
        1 - Engine recebe uma operação do arquivo JSON Lines
        2 - LogManager adiciona a operação no histórico
        3 - DiskManager obtém o registro com a chave correspondente
        4 - DiskManager marca o registro como inativo
        4 - A engine gera a resposta correta para o usuário, de acordo com os passos anteriores
    */
    void delete(String operationJson);
}
