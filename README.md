# Adaptative Storage Engine

## Estrutura de Dados II - 2026.2

- [Github - storage-engine](https://github.com/samuelsilva07/storage-engine)
- [YouTube - apresentação da engine](https://www.youtube.com/watch?v=xN9j3O7aG28)

### Integrantes

- Murilo Caetano
- Pedro Poiares
- Samuel Pereira

### Objetivo

- Implementar operações de PUT/GET/DELETE na engine
- Garantir a persistência do disco após encerramento e reinicialização
- Possibilitar a inserção de valores de tamanho variável
- Desenvolver uma verificação básica de integridade
- Promover uma recuperação básica após interrupção abrupta

### Prioridades de projeto

As decisões da engine seguem estas prioridades, e várias escolhas descritas neste documento são consequência delas:

- **Integridade e durabilidade acima de desempenho.** Por isso cada gravação é forçada ao disco (`fsync`) e cada registro tem checksum, mesmo com o custo na vazão.
- **Falhar de forma explícita, nunca silenciosa.** Por isso um arquivo com a cauda corrompida não é aberto sem que isso seja pedido, e uma corrupção encontrada em um GET ou VERIFY vira erro, não um valor errado.
- **Nunca apagar dados sem confirmação direta do usuário.** Por isso o truncamento da parte corrompida só acontece no modo de truncamento, ativado de forma explícita.

### Visão geral da execução

A engine lê um arquivo JSON Lines com operações, executa uma operação por linha, na ordem em que aparecem, e escreve uma resposta para cada uma em outro arquivo JSON Lines.

O caminho de uma execução completa é:

```
run.sh → Main → App → EngineController ─┬→ LogManager       (histórico)
                                        ├→ StorageEngine ─┬→ MapManager   (RAM)
                                        │                 └→ DiskManager  (disco)
                                        └→ ResponseManager  (respostas)
```

- **run.sh**: adapta a engine ao formato de execução da disciplina (`--data-dir`, `--input`, `--output`). Compila o projeto, aponta a pasta `data/` para o `--data-dir`, executa a engine com o arquivo de entrada e copia o arquivo de respostas para o `--output`.
- **Main / App**: ponto de entrada. O `App` pede o caminho do arquivo `.jsonl` de operações, valida se ele existe e pode ser lido, e envia cada linha do arquivo para o `EngineController`.
- **EngineController**: recebe cada linha, registra a operação no histórico (`LogManager`), chama a operação correspondente na `StorageEngine` e gera a resposta (`ResponseManager`).
- **StorageEngine**: executa as operações propriamente ditas, consultando a tabela de endereços na RAM (`MapManager`) e o arquivo de registros em disco (`DiskManager`).

Exemplo de uso:

```
./run.sh --data-dir /data --input /input/workload.jsonl --output /output/results.jsonl
```

### Arquivos em disco

Todos os arquivos da engine ficam na pasta `data/`:

| Arquivo | Responsável | Conteúdo |
|---|---|---|
| `engineRecords.dat` | DiskManager | Registros (chave e valor) em formato binário. É a fonte da verdade da engine. |
| `engineLog.jsonl` | LogManager | Histórico de todas as operações recebidas, em ordem cronológica, uma por linha. |
| `engineResponse.jsonl` | ResponseManager | Respostas da execução atual, uma por operação. É recriado a cada execução. |
| `dataTemp.dat` | DiskManager | Arquivo temporário usado apenas durante a compactação. |

#### Formato de um registro

Cada registro é gravado no fim do arquivo `engineRecords.dat`, com um cabeçalho de tamanho fixo (21 bytes) seguido do valor:

| Campo | Tamanho | Descrição |
|---|---|---|
| Marcador de sincronização | 4 bytes | Sequência fixa `RECD`, que identifica o início de um registro |
| Status | 1 byte | `1` = ativo, `0` = inativo (removido ou substituído) |
| Chave | 8 bytes | Chave do registro (uint64) |
| Tamanho do valor | 4 bytes | Quantidade de bytes do valor, o que permite valores de tamanho variável |
| Checksum | 4 bytes | CRC32C calculado sobre a chave, o tamanho e o valor, usado para detectar corrupção |
| Valor | variável | Valor do registro, em UTF-8 (até 64 MiB) |

Um registro nunca é sobrescrito: uma nova versão é sempre adicionada no fim do arquivo, e a versão antiga apenas tem o seu status alterado para inativo. Isso mantém as escritas sequenciais e evita que um crash no meio de uma escrita danifique registros que já existiam.

#### Compactação

Com o tempo, o arquivo acumula registros inativos. Depois de um PUT ou DELETE, o DiskManager verifica se **25% ou mais** do arquivo é composto por registros inativos **e** se o arquivo tem mais de **4 MiB**. Se sim, ele compacta o arquivo:

1. Copia apenas os registros ativos (com checksum válido) para `dataTemp.dat`
2. Substitui `engineRecords.dat` por `dataTemp.dat` de forma atômica
3. Marca a tabela de endereços da RAM como desatualizada, já que os registros mudaram de posição

Na próxima operação, o MapManager percebe que a tabela está desatualizada e a reconstrói a partir do disco. A compactação é apenas uma limpeza: se ela falhar, a operação que a disparou continua válida e apenas um aviso é exibido. Um caso típico de falha é encontrar um registro ativo com checksum inválido, situação em que a compactação é abortada e o arquivo original é mantido intacto. Enquanto essa corrupção existir, cada PUT ou DELETE tenta compactar de novo e o arquivo cresce sem limite (ver "Garantias e limitações").

### Utilização da memória RAM

O MapManager mantém em memória uma tabela hash com o par **chave → endereço do registro no arquivo**. Com ela, a engine localiza um registro no disco em tempo constante, sem precisar percorrer o arquivo.

A tabela é apenas um índice temporário: ela nunca é salva em disco. Sempre que a engine é iniciada, ou depois de uma compactação, a tabela é reconstruída a partir dos registros ativos do arquivo de dados.

### Inicialização e recuperação após interrupção

Ao iniciar, a engine executa os passos abaixo:

1. O DiskManager percorre o arquivo `engineRecords.dat` desde o início, lendo um cabeçalho por vez. Um cabeçalho só é aceito se tiver o marcador `RECD`, um status válido e um tamanho de valor que caiba no arquivo.
2. Se sobrarem bytes no fim do arquivo que não formam um registro válido (por exemplo, um registro gravado pela metade porque a engine foi interrompida durante a escrita), o arquivo é considerado com a **cauda corrompida**:
    - no modo padrão, a engine se recusa a abrir o arquivo e informa a partir de qual byte está o problema;
    - no modo de truncamento (`new DiskManager(pasta, true)`), a parte corrompida é removida e a engine continua a partir do último registro válido.
3. O DiskManager monta a tabela de chaves e endereços apenas com os registros **ativos**. Se encontrar duas versões ativas da mesma chave (o que acontece quando a engine é interrompida entre gravar a nova versão e desativar a antiga), mantém a mais recente, que é a que aparece por último no arquivo, e marca a anterior como inativa.
4. O MapManager recebe essa tabela e a mantém na RAM.

#### Cenários de falha

| Cenário | Resultado |
|---|---|
| Interrupção no meio de um PUT (registro incompleto no fim do arquivo) | A abertura falha e informa o byte do problema. No modo de truncamento, a cauda é removida e os registros anteriores permanecem. |
| Interrupção entre gravar o registro novo e desativar o antigo | A chave fica com duas versões ativas. O reparo na abertura mantém a mais recente. |
| Interrupção durante a compactação | O arquivo original está intacto, pois a compactação trabalha em um temporário. O `dataTemp.dat` pode sobrar e é zerado na próxima compactação. |
| Byte da chave ou do valor corrompido | O checksum detecta: o GET lança exceção e o VERIFY responde `verify_failed`. |
| Marcador, tamanho ou status inválido em um cabeçalho | A varredura para nesse ponto. A abertura falha ou, no modo de truncamento, tudo a partir dali é descartado, inclusive registros bons que vêm depois. |
| PUT ou DELETE já respondido com `ok` | Sobrevive a uma queda de energia, pois houve `fsync` antes da resposta. |

Erros em que o cabeçalho continua utilizável não são tratados pela recuperação. Quem os detecta é o checksum.

### Protocolo de entrada e saída

Cada linha do arquivo de entrada é uma operação em JSON, com um `id` único que é repetido na resposta:

```
{"id": 1, "op": "put", "key": 91, "value": "abc"}
{"id": 2, "op": "get", "key": 91}
{"id": 3, "op": "delete", "key": 91}
{"id": 4, "op": "verify"}
```

As respostas possíveis são:

| Status | Quando acontece |
|---|---|
| `ok` | A operação foi concluída. No GET, a resposta também traz o `value`. |
| `not_found` | GET ou DELETE de uma chave que não existe na engine. |
| `internal_error` | Falha ao gravar um PUT (`put_failed`) ou corrupção encontrada no VERIFY (`verify_failed`). A resposta traz o motivo em `message`. |

```
{"id": 1, "status": "ok"}
{"id": 2, "status": "ok", "value": "abc"}
{"id": 10, "status": "not_found"}
{"id": 11, "status": "internal_error", "message": "verify_failed"}
```

### Operação PUT

1. O `EngineController` recebe a linha da operação, e o `LogManager` a adiciona ao fim do histórico (`engineLog.jsonl`) e a converte em um objeto `Operation`, com o id, o tipo, a chave e o valor.
2. A `StorageEngine` pergunta ao MapManager se a chave já existe (`containsAddress`). Se existir, obtém o endereço da versão atual (`getAddress`); se não existir, o endereço antigo é `null`.
3. A `StorageEngine` cria o `Record` com a chave e o valor. O tamanho do valor é calculado em bytes.
4. O DiskManager grava o novo registro no fim do arquivo, com status ativo e checksum, e força a gravação no disco (`fsync`).
5. Se havia um endereço antigo, o DiskManager marca a versão antiga como inativa. Assim, um PUT para uma chave existente substitui o valor anterior. Como o registro novo já está no disco antes desse passo, nunca existe um instante sem uma versão válida da chave. Essa invalidação não recebe `fsync` próprio, para evitar mais um `fsync` por operação. Se a engine for interrompida antes dela, a chave fica com duas versões ativas, o que é reparado na inicialização (passo 3 da recuperação).
6. O DiskManager verifica se é preciso compactar o arquivo e retorna o endereço do novo registro.
7. O MapManager associa a chave ao novo endereço (`putAddress`).
8. O `ResponseManager` adiciona a resposta: `ok` se a gravação deu certo, ou `internal_error` (`put_failed`) se houve erro ao acessar o disco.

### Operação GET

1. O `EngineController` recebe a linha da operação, e o `LogManager` a registra no histórico e a converte em um objeto `Operation`.
2. A `StorageEngine` pede ao MapManager o endereço da chave (`getAddress`).
    - Se a chave não existir, o MapManager lança `AddressNotFoundException`.
3. O DiskManager lê o cabeçalho no endereço, confere se o registro está ativo, lê o valor e confere o checksum.
    - Se o registro não estiver ativo, o valor retornado é `null`.
    - Se o checksum não bater, o registro está corrompido, e o DiskManager lança uma exceção.
4. O `ResponseManager` adiciona a resposta: `ok` com o `value` encontrado, ou `not_found` se a chave não existe ou o registro não pôde ser lido.

### Operação DELETE

1. O `EngineController` recebe a linha da operação, e o `LogManager` a registra no histórico e a converte em um objeto `Operation`.
2. A `StorageEngine` pede ao MapManager o endereço da chave (`getAddress`).
    - Se a chave não existir, o MapManager lança `AddressNotFoundException`.
3. O DiskManager altera o status do registro para inativo, o que muda apenas 1 byte, força a gravação no disco e verifica se é preciso compactar o arquivo.
4. O MapManager remove a chave da tabela (`removeAddress`).
5. O `ResponseManager` adiciona a resposta: `ok` se o registro foi removido, ou `not_found` se a chave não existe.

### Operação VERIFY

A operação VERIFY confere a integridade de todo o arquivo de registros.

1. O `EngineController` recebe a linha da operação, e o `LogManager` a registra no histórico. Essa operação não possui chave.
2. A `StorageEngine` obtém do MapManager a lista de endereços (`getAddressList`) e chama a verificação do DiskManager.
3. O DiskManager percorre o arquivo inteiro e, para cada registro ativo, recalcula o checksum e o compara com o gravado no cabeçalho. Os endereços dos registros corrompidos são adicionados à lista. Ele também confere se não há bytes inválidos no fim do arquivo.
4. O `ResponseManager` adiciona a resposta: `ok` se nenhum registro está corrompido, ou `internal_error` (`verify_failed`) caso contrário.

### Garantias e limitações

#### Garantias

- **Durabilidade.** Quando a engine responde `ok` para um PUT ou DELETE, a alteração já foi forçada ao disco e sobrevive a uma queda de energia.
- **Ordem das escritas.** Em um PUT, o registro novo é gravado e sincronizado antes de o antigo ser desativado. Os dados antigos só deixam de valer depois que os novos estão estáveis em disco.
- **Nenhum dado removido sem pedido explícito.** O truncamento da cauda corrompida só ocorre no modo de truncamento.
- **Compactação segura.** O arquivo original só é substituído, de forma atômica, depois que o temporário está completo e sincronizado.

#### Limitações conhecidas

- **Sem ressincronização.** Um cabeçalho corrompido no meio do arquivo faz a varredura parar ali. No modo de truncamento, tudo o que vem depois dele é perdido.
- **Status fora do checksum.** O status muda durante a operação normal (ao desativar um registro), por isso não entra no cálculo do checksum. Uma corrupção que troque o status por outro valor válido não é detectada: um registro ativo pode virar inativo (perda silenciosa) ou um inativo pode voltar a ficar ativo.
- **Compactação travada por corrupção.** Enquanto houver um registro ativo corrompido, a compactação falha a cada tentativa e o arquivo cresce sem limite.
- **Avisos apenas no console.** Falhas de compactação e truncamentos são reportados por mensagem no console, sem um sinal que a engine possa tratar por código.
- **Sem controle de concorrência.** A engine é de uso single-thread e não usa trava de arquivo. Duas instâncias abrindo a mesma pasta corrompem os dados.
- **Desempenho limitado pela durabilidade.** Há um `fsync` por operação e não há escrita em lote, o que limita a vazão. É uma consequência direta da prioridade dada à durabilidade.

#### Fora do escopo

Foram descartados por estarem além do escopo do projeto: log de escrita antecipada (*write-ahead log*), ressincronização após corrupção, extração de seções corrompidas para um arquivo separado e recuperação de registros dentro da cauda truncada.

### Classes utilizadas

#### App / Main

Ponto de entrada do programa. Lê o caminho do arquivo de operações, valida o arquivo e envia cada linha para o `EngineController`.

#### EngineController

Coordena a execução de cada operação: registra no histórico, identifica o tipo da operação, chama o método correspondente da `StorageEngine` e gera a resposta com o `ResponseManager`.

#### StorageEngine

Executa as operações PUT, GET, DELETE e VERIFY, combinando a tabela de endereços da RAM (`MapManager`) com o acesso ao disco (`DiskManager`). Retorna para o `EngineController` se cada operação foi bem-sucedida.

#### DiskManager

Controla o arquivo de registros diretamente: grava novos registros no fim do arquivo, lê valores, marca registros como inativos, valida checksums, compacta o arquivo e recupera o estado na inicialização.

#### MapManager

Mantém na RAM a tabela hash de chaves e endereços. É montada a partir do DiskManager na inicialização e recarregada automaticamente sempre que o DiskManager compacta o arquivo. Lança `AddressNotFoundException` quando a chave consultada não existe.

#### LogManager

Mantém o histórico das operações recebidas em `engineLog.jsonl`, em ordem cronológica, e converte cada linha de operação em um objeto `Operation`.

#### ResponseManager

Escreve as respostas da engine em `engineResponse.jsonl`, uma linha por operação, no formato JSON Lines. Trata caracteres especiais do valor (aspas, barras e quebras de linha) para manter cada linha um JSON válido.

#### Record

Representa um registro: status, chave, tamanho do valor em bytes e valor.

#### Operation

Representa uma operação lida do arquivo de entrada: id, tipo (`put`, `get`, `delete` ou `verify`), chave e valor.

#### AddressNotFoundException / RecordNotFoundException

Exceções que indicam, respectivamente, que uma chave não possui endereço na tabela da RAM e que um endereço não aponta para um registro válido.
