# NickBar

O NickBar é um reprodutor de músicas locais para Android. Ele permite organizar a biblioteca, criar playlists e ouvir os arquivos do dispositivo sem conexão com a internet.

## Capturas de tela

### Biblioteca

Mostra a navegação entre músicas, artistas, álbuns, playlists e gêneros.

<img width="280" alt="musicas" src="https://github.com/user-attachments/assets/dd251ef8-8b0f-45dc-9c53-8a4283c7bafa" />
<img width="280" alt="artistas" src="https://github.com/user-attachments/assets/2b8748f1-f77e-4f9c-87ec-aa0fac75332a" />
<img width="280" alt="albuns" src="https://github.com/user-attachments/assets/4c871f79-561d-4bdb-8461-3eb0a006cb1d" />
<img width="280" alt="playlists" src="https://github.com/user-attachments/assets/2e4e76ba-d13e-4c1a-811b-30804b5a3d1c" />
<img width="280" alt="genero" src="https://github.com/user-attachments/assets/f5d5f11f-dd55-4994-b77b-0db32ee10641" />

<!-- ![Biblioteca do NickBar com a lista de músicas e o miniplayer](docs/screenshots/biblioteca.png) -->

### Tela de reprodução

Mostra a capa do álbum, os controles de reprodução e o visualizador de áudio.

<img width="280" alt="player_vertical" src="https://github.com/user-attachments/assets/7db547f2-0f83-43d1-afb0-712b8a784641" />

<!-- ![Tela de reprodução do NickBar com a capa, os controles e o visualizador](docs/screenshots/player.png) -->

### Letras sincronizadas

Mostra uma letra sincronizada com a linha atual em destaque.

<img width="280" alt="letras" src="https://github.com/user-attachments/assets/ef6936e6-1ade-4014-adae-d2ac7e2e8fc0" />

<!-- ![Tela de letras sincronizadas com a linha atual destacada](docs/screenshots/letras.png) -->

### Equalizador

Mostra as bandas de frequência e as predefinições de áudio.

<img width="280" alt="equalizador" src="https://github.com/user-attachments/assets/c15d66b3-b1c2-4f82-ae85-ce8aa3a56b12" />

<!-- ![Equalizador do NickBar com controles de frequência e predefinições](docs/screenshots/equalizador.png) -->

### Reprodução na horizontal

Mostra a capa e os dados da faixa ao lado dos controles de reprodução.

<img width="1600" height="680" alt="player_horizontal" src="https://github.com/user-attachments/assets/fdf696aa-9af6-40c1-9849-ea8e9d4a8830" />

### Escolha de temas

Mostra a variedade de temas que podem ser escolhidos.

<img width="500" alt="temas" src="https://github.com/user-attachments/assets/d7d90946-4d87-456d-b645-7bbf8b2622fd" />

### Discord Rich Presence

Mostra a função do rich presence implementada ao Discord.

<img width="581" height="252" alt="discord" src="https://github.com/user-attachments/assets/15ad3abc-631c-431a-9f0a-a39d5b00d0b3" />


## Recursos

- **Biblioteca local** com seleção de até três pastas, busca por faixa e ordenação de A–Z ou Z–A.
- **Playlists e fila de reprodução** com capas personalizadas, descrições, favoritos e opções para organizar as próximas faixas.
- **Gerenciamento de músicas** com edição de etiquetas dentro do app e exclusão de arquivos mediante confirmação, individualmente ou por seleção múltipla.
- **Controles de reprodução** com modo aleatório, repetição, velocidade de até 2×, ReplayGain e temporizador de sono.
- **Transições entre faixas** com crossfade configurável e ajustes por faixa nas playlists criadas pelo usuário.
- **Equalizador** por bandas, com predefinições e reverberação em dispositivos compatíveis.
- **Letras locais e sincronizadas** com suporte a letras embutidas em arquivos compatíveis, arquivos `.lrc` e edição manual.
- **Personalização da interface** com temas de cores, tema baseado em uma imagem escolhida pelo usuário e ajuste de opacidade do fundo da biblioteca.
- **Visualizadores de áudio** com barras de frequência e espectrograma, além de um layout de reprodução adaptado à orientação horizontal.
- **Idioma da interface** em português do Brasil ou inglês, com opção de seguir o idioma do sistema.
- **Integrações e backup** com busca de capas no Wikimedia Commons, Discord Rich Presence e importação e exportação de backups.
- **Discord Rich Presence** exibe no seu perfil do Discord a faixa em reprodução no NickBar, com título, artista e detalhes do áudio, como formato e taxa de amostragem.

## Letras de músicas

O NickBar dá prioridade à letra salva manualmente. Em seguida, procura uma letra embutida no arquivo de áudio e, por fim, um arquivo `.lrc` na mesma pasta e com o mesmo nome da faixa.

Por exemplo, para a faixa `Minha Música.flac`, use `Minha Música.lrc`. Também é possível escolher um arquivo em **Editar letra → Importar arquivo .lrc**. O botão **Pesquisar no Google** abre a busca no navegador com o artista e o título da faixa.

## Relatar um problema

Abra uma issue no GitHub e informe a versão do NickBar, o modelo do aparelho, a versão do Android e os passos para reproduzir o problema. Se possível, inclua uma captura de tela ou um trecho do log.
