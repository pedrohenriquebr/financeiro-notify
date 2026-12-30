# Financeiro Notificações

Aplicativo Android nativo (Kotlin + Jetpack Compose Material 3) de uso pessoal para capturar notificações de transações dos bancos **Inter**, **Itaú** e **Contabilizei Bank**, filtrá-las localmente e exportá-las em JSON para uma pasta do Google Drive do usuário.

> **Importante:** as notificações são apenas uma prévia. O extrato oficial importado posteriormente é a fonte de verdade. Na dúvida, o app preserva o registro e marca para revisão.

## Telas

> Screenshots reais das telas Compose, gerados por Roborazzi sobre Robolectric (sem emulador) a partir dos testes em `app/src/test/java/com/example/ui/ScreenshotTest.kt`, com dados fictícios de exemplo — nenhum dado real. São regenerados a cada `testDebugUnitTest` e commitados automaticamente pelo CI.

| Principal (conectado) | Principal (sem permissão) | Ajustes |
|---|---|---|
| ![Principal conectado](docs/screenshots/principal-conectado.png) | ![Principal sem permissão](docs/screenshots/principal-sem-permissao.png) | ![Ajustes](docs/screenshots/ajustes.png) |

## 1. Configuração no Google Cloud (OAuth Android + Drive API)

1. Acesse o [Google Cloud Console](https://console.cloud.google.com/) e crie um novo projeto.
2. Em **APIs e serviços → Biblioteca**, ative a **Google Drive API**.
3. Em **Tela de consentimento OAuth**:
   - Escolha **Externo** (se usar conta pessoal Gmail).
   - Preencha nome do app, e-mail de suporte e e-mail do desenvolvedor.
   - Adicione apenas o escopo **`https://www.googleapis.com/auth/drive.file`**.
   - **Atenção:** com app OAuth externo em modo **"Testing"**, a autorização pode expirar em **7 dias**. Para uso contínuo, altere o status de publicação para **"In production"** e confira as exigências atuais do Google para apps que usam apenas `drive.file`.
4. Em **Credenciais → Criar credenciais → ID do cliente OAuth**:
   - Tipo de aplicativo: **Android**.
   - Nome do pacote (`applicationId`): `com.aistudio.financeironotificacoes.krmqpv` (definido em `app/build.gradle.kts`).
   - Impressão digital **SHA-1** do certificado da keystore usada para assinar o APK.
   - **Importante:** não crie client secret, service account nem arquivo `credentials.json` para o app (a conta de serviço do canal automático é usada só no desktop). O app usa `AuthorizationClient` (Google Identity Services) com fluxo nativo OAuth sem segredo embutido.

### Cuidados com a keystore
- Use **sempre a mesma keystore** para compilar suas atualizações.
- Trocar a keystore impede atualizar o app instalado sobre a versão anterior e invalida a associação OAuth (SHA-1).
- **Nunca** faça commit da keystore no repositório.

Para obter o SHA-1 de uma keystore:
```bash
keytool -list -v -keystore /caminho/para/sua.keystore -alias seu_alias
```

## 2. Gerar e instalar o APK de debug

```bash
./gradlew :app:assembleDebug
```
O APK é gerado em `app/build/outputs/apk/debug/app-debug.apk`. Transfira para o aparelho e instale diretamente (habilitando a instalação de fontes desconhecidas para o gerenciador de arquivos).

## 3. Permissões e configuração no Android

### Acesso a notificações
1. Abra o app → na tela **Principal**, toque em **Permissão**.
2. Ative **Financeiro Notificações**.
3. **Android 13 ou superior:** se a chave estiver bloqueada por *"Configuração restrita"*, abra **Configurações → Apps → Financeiro Notificações → menu (⋮) → Permitir configurações restritas**, e depois volte para conceder o acesso a notificações.

### Conteúdo sensível no Android 15+
O Android 15+ pode ocultar de `NotificationListenerService` conteúdos classificados pelo sistema como sensíveis (como códigos ou alertas bancários protegidos). O app **não** consegue recuperar esse texto oculto nem tenta burlar essa proteção do sistema.

### Apps monitorados (Inter, Itaú e Contabilizei Bank)
- Valores iniciais (a confirmar no seu aparelho):
  - `br.com.intermedium` → `inter`
  - `com.itau` → `itau`
- **Contabilizei Bank**: pacote confirmado em aparelho real `br.com.contabilizei.app` → `contabilizei` (notifica inclusive Pix enviado, diferente do Inter). Se o seu aparelho mostrar outro pacote, ajuste em **Ajustes → Apps monitorados → Escolher app** (ou **Digitar pacote**).
- O app lista apenas apps com intent `MAIN/LAUNCHER` via `<queries>`, sem usar `QUERY_ALL_PACKAGES`.

### Avisos para categorizar
- A cada saída capturada, o app mostra um aviso para escolher a categoria. Há no máximo um aviso por vez: se outra pendência já estiver na barra, ele vira "N gastos para revisar".
- **Android 13 ou superior:** permita os avisos em **Ajustes → Avisos para categorizar**. Sem a permissão, a captura e a aba Revisar funcionam normalmente.
- **Android 12 ou superior:** se o gasto tem categoria sugerida, dá para confirmar pelo próprio aviso; com a tela bloqueada, o Android pede o desbloqueio antes. Em versões anteriores, o aviso só abre o app.
- Na tela bloqueada, a versão pública do aviso não tem valor nem nome. Se o Android estiver configurado para mostrar todo o conteúdo na tela bloqueada, ligue **Ocultar valores nos avisos**.
- Entre 22h e 8h, o aviso chega sem som.

### Limites
- A aba **Limites** acompanha gastos por dia, semana (segunda a domingo) ou mês. Eles podem ser criados no celular ou vir prontos na configuração do desktop; nada do celular vai para o Drive nem muda o desktop.
- Importar a configuração de novo atualiza os limites importados que estão no arquivo. Limites criados no celular e limites importados que você salvou de novo no aparelho não são sobrescritos, e o resumo antes de confirmar diz quais foram mantidos. Os que não estão no arquivo ficam como estão.
- Conta apenas gasto confirmado, pela data da compra ou do lançamento; estornos abatem. O que falta classificar aparece à parte, como "a revisar". Confirmado soma as transações oficiais do extrato importado e os gastos confirmados no celular não vinculados a ele: quando a compra é vinculada ao extrato, quem conta passa a ser a transação oficial. Sem vínculo (valores iguais em dias próximos, conta que não bate, datas a mais de 3 dias), a mesma compra pode contar duas vezes.
- Sem categoria escolhida, o limite conta qualquer gasto. Escolher um grupo inclui as categorias abaixo dele.
- **Dia a dia** é um modelo de limite mensal com meta para hoje: (limite − gasto até ontem) ÷ dias restantes, com teto ajustável.
- A aba **Principal** mostra a meta de hoje e os três limites ativos com maior percentual confirmado; tocar no card abre **Limites**.
- O orçamento e as metas do desktop são somente leitura; dá para criar uma cópia editável no celular a partir deles.
- Os alertas de limite são avaliados ao classificar, ao importar o retrato ou a configuração e ao abrir o app. Cada limiar avisa uma vez por período. Entre 22h e 8h os de semana e mês esperam as 8h, e os do dia são descartados; a partir do quarto aviso do dia, chegam sem som.
- **Ajustes** fica na engrenagem do topo.

### Lembrete de almoço
- Por padrão, às 12:00 de segunda, terça, quarta e sexta. Em **Ajustes → Lembrete de almoço** dá para desligar e mudar o horário e os dias. O Android pode atrasar o aviso alguns minutos; com mais de 3 horas de atraso, ele não aparece naquele dia.
- Se já houver gasto confirmado hoje na categoria de referência (Alimentação, com as que estão abaixo dela), mostra quanto foi; senão, pergunta "Já almoçou?". O que está a revisar não conta. Nos dois casos, mostra o progresso do limite de referência, se houver.
- Também pode vir do desktop, no campo opcional `lembreteAlmoco` da configuração: `{"ligado": true, "horario": "12:00", "dias": ["seg", "ter", "qua", "sex"], "categoriaId": "<id>", "limiteId": "<id>" ou null}`. Os dias são `seg`, `ter`, `qua`, `qui`, `sex`, `sab` e `dom`. Sem `limiteId`, vale o limite semanal que usa a categoria. Um arquivo sem o campo mantém o lembrete atual.
- Diferentemente dos limites, uma alteração feita em **Ajustes** não é sobrescrita: a importação mantém ligado, horário e dias do celular e avisa no resumo. Para voltar a seguir o desktop, toque em **Usar o do desktop na próxima importação**. Categoria e limite de referência seguem sempre o arquivo.
- Na tela bloqueada e com **Ocultar valores nos avisos**, não mostra valor nem nome.

### Regras de categorização
- As regras vêm prontas na configuração do desktop e só sugerem: nada é confirmado sozinho, e um movimento já decidido não recebe sugestão de regra. Uma regra que casa vence a última categoria usada no mesmo estabelecimento.
- Importar a configuração troca o conjunto inteiro de regras. Um arquivo antigo, sem o campo `regras`, mantém as atuais; `"regras": []` apaga todas.
- A regra é comparada com o estabelecimento e também com título e texto do aviso, sem diferenciar maiúsculas, mas diferenciando acentos.
- O aviso não informa a conta, só o banco. Uma regra restrita a uma conta vale quando o banco do aviso corresponde ao banco ou ao apelido dessa conta no estado importado do desktop; sem estado importado, ela não é aplicada. Duas contas no mesmo banco não são distinguidas.
- Regra de receita não gera "Confirmar" no aviso, que sempre grava gasto. Regra de categoria de transferência não gera atalho nem no aviso nem em Revisar.

### Bateria e execução contínua
- Em **Ajustes → Bateria e execução em segundo plano**, desative restrições agressivas de bateria do fabricante (Samsung, Xiaomi, Motorola etc.) para evitar que o sistema encerre o listener.
- **Forçar a parada** do app interrompe a captura até que ele seja aberto novamente.
- Notificações dispensadas enquanto o serviço estava desligado não são recuperáveis; ao reconectar, o app varre apenas as notificações ainda visíveis na barra.

## 4. Pasta do Google Drive e compartilhamento com o agente

- Com o escopo `drive.file`, o app não acessa uma pasta preexistente apenas pelo ID. Por isso, o próprio app cria a pasta **"Financeiro Notificações"** marcada com `appProperties` (`financeiroNotificacoesFolder=v1`) — procurando antes se já existe uma pasta acessível com essa marca.
- Em **Ajustes → Google Drive**, copie o **ID da pasta** ou toque em **Abrir no Drive**.
- Compartilhe essa pasta como **Leitor** com a conta usada pelo seu agente externo.
- Se a pasta for excluída ou enviada para a lixeira, o app exibe erro visível e oferece o botão **Criar nova pasta no Drive** — nunca recria silenciosamente.

### Canal automático (desktop → celular)

Desligado por padrão. A importação manual em **Ajustes** continua funcionando com ele ligado ou desligado.

1. Em **Ajustes → Canal automático**, toque em **Criar caixas**. O app cria na sua pasta `config-mobile-atual.json` e `estado-mobile-atual.json`, com um conteúdo provisório (`schemaVersion: 0`) que nenhuma importação aceita. Repetir a ação reaproveita as caixas existentes.
2. No Google Drive, compartilhe **os dois arquivos** como **Editor** com a conta de serviço do canal. A credencial dela fica só no desktop, nunca no app.
3. Depois do teste real do canal, ligue **Importar automaticamente**. O app confere as caixas ao abrir e a cada 6 horas, com internet.

- Quem publica deve **atualizar o conteúdo** dos dois arquivos, mantendo o ID. Um arquivo novo com o mesmo nome, criado por outra conta, não é visível ao app com `drive.file`.
- O conteúdo segue os mesmos contratos e limites de tamanho da importação manual (2 MB para a configuração, 10 MB para o retrato). Versão igual ou mais antiga é ignorada.
- Um retrato com menos da metade das transações do atual (a partir de 20) não é importado: aparece no cartão, à espera de **Importar mesmo assim**.
- Se uma caixa precisar ser recriada, o automático desliga: compartilhe a nova antes de religar.
- Falhas aparecem no cartão e não apagam nada. As de rede e autorização são repetidas depois.

## Extrato, regras, PIN e cifra do canal

Tudo fica em **Ajustes**. **PIN** e **cifra** nascem desligados, assim como o **canal automático**.

### Extrato pelo celular
- **Usar:** com o Drive conectado, em **Extrato pelo celular** toque em **Escolher arquivo** e confirme. Aceita OFX ou CSV de texto, até 3 MB.
- **Testar:** envie um extrato fictício, confira o arquivo `extrato-v1-…` na pasta do app e envie o mesmo de novo: ele não deve ser duplicado (comparação pelo SHA-256 do conteúdo).
- **Limites:** o extrato vai para o seu Drive com o conteúdo completo, em claro se a cifra estiver desligada. O original no celular não é alterado nem apagado; apagar é por sua conta.

### Extrato PDF do Itaú (conta corrente)
- **Usar:** com o Drive conectado e **Cifrar envios** ligado, em **Extrato PDF do Itaú** toque em **Escolher PDF**, confira a prévia e toque em **Enviar**. Até 10 MB e 100 páginas.
- **Limites:** ainda **não validado com um PDF real** no aparelho; um formato diferente do esperado é recusado. "Enviado" não quer dizer importado: isso depende de um desktop compatível com o contrato `contracts/extrato-itau-cc/v1`. O saldo do início do período só é conferido no desktop.

### Regras (consulta)
- **Usar:** importe uma configuração do desktop com regras e toque em **Ver regras**.
- **Testar:** busque por padrão, categoria ou natureza e confira a contagem de capturas recentes.
- **Limites:** não dá para editar no celular. A contagem avalia uma regra por vez, sobre capturas recentes; não diz qual regra foi de fato aplicada.

### Trava por PIN
- **Ativar:** em **Trava por PIN → Definir PIN** (4 a 8 dígitos) e escolha quando bloquear ao sair do app (imediato, 1, 5 ou 15 minutos).
- **Testar:** saia do app, volte depois do tempo escolhido e digite o PIN. Após várias tentativas erradas, há uma espera crescente.
- **Limites:** protege a tela, **não o banco de dados**, que não é cifrado pelo PIN. Os avisos continuam na barra e permitem agir sem o PIN. **Não há recuperação:** sem o PIN, só limpando os dados do app nos ajustes do Android, o que apaga os dados locais, inclusive decisões ainda não enviadas.

### Cifra do canal
Depende de um desktop compatível com o envelope `canal-cifrado-v1`.

1. Com o Drive conectado, em **Cifra do canal** toque em **Gerar e publicar chave**.
2. No Drive, compartilhe `pareamento-mobile-v1.json` como **Leitor** com a conta usada no desktop.
3. Importe a configuração em que o desktop devolve a chave dele, confira se o código é igual ao mostrado no desktop e toque em **O código confere: confirmar**.
4. Ligue **Cifrar envios**.

- **Testar:** tome uma decisão em Revisar e envie um extrato fictício. No Drive, os dois arquivos novos devem conter o envelope cifrado, legível só pelo desktop pareado.
- **Recebimento:** configuração e retrato cifrados são decifrados pelo celular que tem a chave, mesmo com **Cifrar envios** desligado. Arquivos em claro continuam aceitos.
- **Limites:** os lotes `notificacoes-v1-` continuam **em claro**. No Android 12 (API 31) ou superior, a chave privada fica no Android KeyStore; no Android 8 a 11 (API 26 a 30), ou se o aparelho falhar no teste do KeyStore, ela é guardada cifrada e usada na memória. Com a cifra ligada e o pareamento incompleto, decisões e extratos não são enviados. Trocar o par impede abrir arquivos cifrados para a chave anterior.

### Arquivos sensíveis no repositório
- **Testar:** `bash scripts/check-sensitive-files.sh` (ou `--staged`); os testes do script estão em `scripts/test-check-sensitive-files.sh`.
- **Limites:** verifica só a extensão do nome, não o conteúdo, e **ainda não roda no CI**.

## 5. Contrato JSON v1 (regras para o consumidor)

Cada lote é enviado como arquivo UTF-8 **sem BOM** (`application/json`) com nome:
```
notificacoes-v1-AAAAMMDDTHHMMSSZ-<loteId>.json
```

Exemplo **FICTÍCIO**:
```json
{
  "schemaVersion": 1,
  "loteId": "00000000-0000-4000-8000-000000000000",
  "geradoEm": "2030-01-15T13:05:00Z",
  "registros": [
    {
      "id": "<sha256>",
      "conteudoHash": "<sha256>",
      "chaveNotificacao": "<sha256 de sbn.key>",
      "banco": "inter",
      "pacote": "br.com.intermedium",
      "dataHora": "2030-01-15T10:04:32.123-03:00",
      "valorCentavos": 12345,
      "moeda": "BRL",
      "sinal": -1,
      "tipo": "compra",
      "situacao": "efetivada",
      "estabelecimento": "LOJA FICTICIA",
      "titulo": "Compra aprovada",
      "texto": "Compra de R$ 123,45 em LOJA FICTICIA",
      "revisar": false,
      "motivosRevisao": []
    }
  ]
}
```

### Obrigações do agente consumidor
- **Deduplicar por `id`**: reenvios e retomadas podem repetir o mesmo `id`.
- Usar `conteudoHash` apenas como alerta de suspeita de duplicata (nunca para descarte automático sem revisão).
- **Ignorar campos desconhecidos** (novos campos opcionais mantêm `schemaVersion: 1`).
- **Rejeitar versões não suportadas** de `schemaVersion`.
- **Não somar automaticamente** registros com `situacao` igual a `"negada"` ou `"agendada"`, nem registros com `revisar: true`.
- Tipo `aplicacao` (sinal `-1`): reserva interna automática (ex.: Porquinho do Inter). O consumidor deve mapear para transferência/cofrinho, **não** despesa.
- `valorCentavos` é sempre inteiro positivo em centavos ou `null`; a direção vem em `sinal` (`-1`, `1` ou `null`).
- Campos nulos (incluindo `moeda` quando desconhecida) são sempre escritos explicitamente.

### Contrato Eventos v1 (decisões do usuário)

As decisões tomadas em Revisar ou pelo aviso vão para a **mesma pasta**, em arquivos imutáveis. O consumidor deve separar os dois tipos pelo prefixo do nome:

| Prefixo | Conteúdo | Nome |
|---|---|---|
| `notificacoes-v1-` | Lote de capturas | `notificacoes-v1-AAAAMMDDTHHMMSSZ-<loteId>.json` |
| `eventos-decisao-v1-` | Eventos de decisão | `eventos-decisao-v1-<arquivoId>.json` |

Exemplo **FICTÍCIO**:
```json
{
  "schemaVersion": 1,
  "arquivoId": "<sha256>",
  "dispositivoId": "00000000-0000-4000-8000-00000000000d",
  "geradoEm": "2030-01-15T13:05:00.123Z",
  "eventos": [
    {
      "eventoId": "00000000-0000-4000-8000-000000000001",
      "sequencia": 1,
      "criadoEm": "2030-01-15T13:05:00.123Z",
      "tipo": "ignorado",
      "registroId": "<sha256>",
      "grupoId": "<id do grupo de avisos>",
      "chaveNotificacao": "<sha256 de sbn.key>",
      "natureza": null,
      "categoriaId": null,
      "categoriaNome": null,
      "configVersao": null,
      "nota": null
    }
  ]
}
```

- `arquivoId` é o SHA-256 dos `eventoId` em ordem de `sequencia`, separados por `\n`. O mesmo conjunto de eventos gera sempre o mesmo arquivo.
- `geradoEm` é o instante do evento mais recente do arquivo, não o do envio.
- Cada arquivo tem no máximo 200 eventos de um único `dispositivoId`, em ordem de `sequencia`.
- **Deduplicar por `eventoId`**: um reenvio pode repetir eventos.
- No app, "Enviado" significa apenas que o arquivo chegou ao Drive.

## 6. Como adicionar um novo caso de teste (anonimizado)

1. Pegue uma notificação real e **substitua** nomes, estabelecimentos, números de cartão (`0000`), CPFs e valores por dados fictícios.
2. Abra `app/src/test/resources/fixtures_notificacoes_ficticias.json`.
3. Adicione uma entrada com prefixo `FICTICIO_` em `nome`, preenchendo `banco`, `titulo`, `texto` e o resultado esperado (`descartada`, `motivoDescarte`, `valorCentavos`, `moeda`, `sinal`, `tipo`, `situacao`, `estabelecimento`, `revisar`, `motivosRevisao`).
4. Execute os testes unitários:
```bash
./gradlew :app:testDebugUnitTest
```

## 7. Privacidade

- Os dados saem do aparelho exclusivamente para a API REST do Google Drive (`drive.file`).
- Sem analytics, crash reporting, anúncios, Firebase ou backend próprio.
- `allowBackup="false"`, `dataExtractionRules` excluindo todos os domínios, `usesCleartextTraffic="false"` e `FLAG_SECURE` nas telas.
- Nenhum log contém título, texto, valor, estabelecimento, access token ou corpo HTTP.
- Permissões limitadas a `INTERNET`, `ACCESS_NETWORK_STATE` e `POST_NOTIFICATIONS` (opcional, só para os avisos de categorizar), além de `BIND_NOTIFICATION_LISTENER_SERVICE` no serviço.
