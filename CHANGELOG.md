# Changelog

Todas as mudanças notáveis deste projeto são documentadas neste arquivo.
O formato segue [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/)
e o versionamento é semântico (major.minor.patch).

Ao lançar uma versão: atualize `versionName`/`versionCode` em
`app/build.gradle.kts`, adicione a seção aqui e a entrada correspondente em
`app/src/main/java/com/example/ui/AppChangelog.kt` (changelog exibido no app).

## [1.2.0] - 2026-12-28

### Adicionado

- Aba Movimentos: capturas do mês, com navegação entre meses
- Totais do mês com o rótulo "Prévia, não conciliado"
- Motivo visível nos itens que ficam fora da soma

### Segurança

- APK publicado não é mais depurável

## [1.1.0] - 2026-12-27

### Adicionado

- Tela de versão em Ajustes (versão, código e data do build)
- Changelog embutido na tela de versão
- Versionamento semântico major.minor.patch

## [1.0.0] - 2026-12-25

### Adicionado

- Filtro de notificações promocionais do Inter na captura
- Captura de compras do Itaú e Pix da Contabilizei
- Sincronização com o Google Drive
