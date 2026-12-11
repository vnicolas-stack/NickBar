# NickBar

O NickBar é um reprodutor de músicas locais para Android. Organize a biblioteca, crie playlists e ouça os arquivos do aparelho sem conexão com a internet. O app também oferece letras sincronizadas, visualizadores de áudio e ajustes de reprodução.

[Baixar a versão mais recente](https://github.com/vnicolas-stack/NickBar/releases/latest) · [Histórico de versões](https://github.com/vnicolas-stack/NickBar/releases) · [Relatar um problema](https://github.com/vnicolas-stack/NickBar/issues)

## Instalação e atualizações

O NickBar requer **Android 11 ou superior**.

1. Abra a [última release](https://github.com/vnicolas-stack/NickBar/releases/latest) e baixe o arquivo **.apk** na seção **Assets**.
2. Abra o APK e confirme a instalação no Android. Se o sistema solicitar, autorize a instalação pela fonte usada para abrir o arquivo.
3. Ao iniciar o NickBar, permita o acesso à biblioteca de áudio ou escolha uma pasta em **Configurações → Biblioteca**.

A **v0.1.6** introduz o atualizador interno. Quem usa a **v0.1.5 ou anterior** precisa instalar o APK da nova versão pelo GitHub. Em instalações compatíveis, é possível atualizar por cima da versão anterior e preservar os dados do app.

A partir da v0.1.6, o NickBar verifica as releases ao abrir e mostra as novidades quando encontra uma atualização. O download pode ser iniciado pelo app, e o Android confirma a instalação. A verificação manual também está em **Configurações → Sobre o NickBar → Verificar atualizações**.

## Recursos

### Biblioteca e playlists

- **Biblioteca local** com seleção de até três pastas de músicas, busca e navegação por músicas, artistas, álbuns e gêneros. O critério de ordenação e a direção A–Z ou Z–A ficam salvos.
- **Playlists personalizadas** com capa, descrição e favoritos. As **playlists inteligentes** podem combinar filtros por formato, favoritas, faixas detectadas recentemente e dias sem ouvir.
- **Mais escutadas** com contagem local de reproduções, pódio animado, barras proporcionais e lista numerada. O cartão usa a capa da faixa líder. A contagem começa na v0.1.6.
- **Possíveis duplicatas** agrupa faixas com título, artista e duração semelhantes e permite comparar formato, bitrate e duração ou ouvir cada versão.
- **Editor de etiquetas** com capa personalizada, título, artista, álbum, gênero e propriedades adicionais, como BPM, nos formatos compatíveis. As alterações são gravadas no arquivo. A biblioteca também permite excluir faixas do aparelho mediante confirmação.

### Reprodução

- **Fila em painel** com a faixa atual em destaque. Adicione faixas, remova várias de uma vez, mova uma para tocar a seguir ou arraste as próximas para reorganizá-las.
- **Controles de áudio** com modo aleatório, repetição, velocidade de até 2×, opção de vincular o tom à velocidade, ReplayGain e temporizador de sono.
- **Repetição A–B** para ouvir um trecho em loop. **Crossfade** configurável e ajustes de transição nas playlists criadas pelo usuário.
- **Equalizador por bandas** com predefinições, reverberação em dispositivos compatíveis e perfis automáticos para alto-falante, áudio com fio ou USB e Bluetooth.
- **Informações da faixa** com formato, bitrate, taxa de amostragem e BPM gravado na etiqueta, quando disponível. O player oferece barras de frequência e espectrograma.
- **Interface personalizável** com temas, plano de fundo com opacidade ajustável, layout na horizontal e animação para faixas sem capa. Os idiomas disponíveis são português do Brasil, inglês, espanhol e francês, com a opção **Idioma do sistema**.

## Letras de músicas

O NickBar dá prioridade à letra salva manualmente, depois à letra embutida no áudio e ao arquivo `.lrc` ao lado da faixa. Também é possível manter a coleção separada em **Configurações → Biblioteca → Pasta de letras**, com arquivos **LRC, TTML, Lyricsfile ou TXT**. Use o mesmo nome base do áudio, por exemplo `Minha Música.flac` e `Minha Música.lrc`.

Na tela de letras, **Editar letra** permite colar o texto ou importar um arquivo. As marcações sincronizadas por linha ou por palavra são exibidas conforme o arquivo fornece esses tempos. **Pesquisar no Google** abre a busca no navegador.

Quando as fontes locais não fornecem letra, o app pode consultar o catálogo configurado e, se habilitados na compilação, LRCLIB e Lyrics.ovh. Os resultados podem ser armazenados no aparelho para consultas futuras, inclusive offline.

## Discord Rich Presence e backup

- **Discord Rich Presence** pode mostrar a faixa em reprodução, com título, artista e informações de áudio, nas versões compiladas com o SDK do Discord.
- Em **Configurações → Backup**, você pode exportar ou importar playlists, regras das playlists inteligentes, letras manuais e ajustes de sincronia. Os arquivos de áudio devem ser copiados separadamente.
- **Configurações → Sobre o NickBar** reúne o guia rápido, informações de privacidade, a versão instalada e atalhos para o GitHub.

## Capturas de tela

### Biblioteca

Navegação entre músicas, artistas, álbuns, playlists e gêneros.

<img width="280" alt="Lista de músicas do NickBar" src="https://github.com/user-attachments/assets/db39e4f9-b07b-4acb-863b-88a509e4b1cd" />
<img width="280" alt="Aba de artistas" src="https://github.com/user-attachments/assets/939ba7c1-589f-4589-8ffa-7ebb617dd469" />
<img width="280" alt="Aba de álbuns" src="https://github.com/user-attachments/assets/fae2ab6a-d91c-4eb4-b293-3b6098bb5b9a" />
<img width="280" alt="Aba de playlists" src="https://github.com/user-attachments/assets/5a182f23-4d8a-46f8-9379-504dfe2f91b9" />
<img width="280" alt="Aba de gêneros" src="https://github.com/user-attachments/assets/e97bc713-ded7-4b23-98e6-d264972dd94d" />>


### Tela de reprodução

Capa do álbum, controles e visualizador de áudio nos modos vertical e horizontal.

<img width="280" alt="Player do NickBar na vertical" src="https://github.com/user-attachments/assets/a79aacab-8ce2-4a95-be52-28f0fa399ccd" />
<img width="850" alt="Player do NickBar na horizontal" src="https://github.com/user-attachments/assets/bd8bce91-24f9-4c9f-99a0-eef7d17b3cc8" />


### Mais escutadas e fila de reprodução

<img width="280" alt="Pódio de faixas mais escutadas e lista numerada" src="https://github.com/user-attachments/assets/43baeb59-e81a-4a5f-ac14-e8b508533e0b" />
<img width="280" alt="Painel da fila sobre o player com a faixa atual em destaque" src="https://github.com/user-attachments/assets/75a52a47-65d3-4454-8256-74265bafbbee" />


### Letras sincronizadas e equalizador

Letra com o trecho atual em destaque e controles de frequência do equalizador.

<img width="280" alt="Letras sincronizadas no NickBar" src="https://github.com/user-attachments/assets/ef6936e6-1ade-4014-adae-d2ac7e2e8fc0" />
<img width="280" alt="Equalizador e predefinições do NickBar" src="https://github.com/user-attachments/assets/c15d66b3-b1c2-4f82-ae85-ce8aa3a56b12" />


### Temas e Discord Rich Presence

<img width="500" alt="Seletor de temas do NickBar" src="https://github.com/user-attachments/assets/dd79a0a1-d67e-455e-994f-401370b5f6b5" />
<img width="581" alt="Faixa do NickBar exibida no Discord" src="https://github.com/user-attachments/assets/27d3d1a9-50bb-4367-9555-ec590fb5b48f" />


### Configurações e atualizações

<img width="280" alt="Configurações com a pasta exclusiva para letras" src="https://github.com/user-attachments/assets/47409eb7-06af-4999-aed8-7c8bd91c03f1" />
<img width="280" alt="Aviso de atualização com notas de lançamento" src="https://github.com/user-attachments/assets/cca207e6-7603-4554-9900-2bbe6ddd426a" />
<img width="280" alt="Página Sobre o NickBar com guia rápido e privacidade" src="https://github.com/user-attachments/assets/61da6cef-4779-4e0e-bd4c-6504c6d21c0d" />


## Compilar o projeto

Abra o repositório no **Android Studio**, com **JDK 17** e o **Android SDK 35** instalados. Sincronize o Gradle e execute a variante `debug`. Também é possível gerar o APK de teste pelo Gradle Wrapper.

```powershell
.\gradlew.bat :app:assembleDebug
```

O APK de teste é gerado em `app/build/outputs/apk/debug/`. Em Linux ou macOS, use `./gradlew` no lugar de `.\gradlew.bat`.

A integração com o Discord é opcional e depende dos arquivos do SDK. Para configurar o catálogo próprio de letras, consulte a [documentação em `lyrics-catalog`](lyrics-catalog/README.md). Uma compilação pode desativar as fontes externas de letras com `-PnickbarUseExternalLyrics=false` e o atualizador do GitHub com `-PnickbarGithubUpdates=false`.

Para distribuir uma atualização no GitHub, use uma tag no formato `vX.Y.Z` que corresponda ao `versionName`, aumente o `versionCode` e mantenha a assinatura da versão anterior. Anexe o APK assinado à release junto com as notas de lançamento.

## Relatar um problema

Abra uma [Issue no GitHub](https://github.com/vnicolas-stack/NickBar/issues) com os passos para reproduzir o problema e o que aconteceu. Em **Configurações → Sobre o NickBar → Copiar informações do app**, copie a versão e o build do NickBar e a versão do Android para colar no relato. Se puder, inclua o modelo do aparelho e uma captura de tela ou um trecho do log.
