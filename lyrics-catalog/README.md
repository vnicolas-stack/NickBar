# Catálogo de letras do NickBar

O Cloudflare D1 guarda as letras por gravação, e o Worker disponibiliza a consulta pelo endereço `/api/get`. O cadastro é feito por você, usando o Wrangler com sua conta da Cloudflare. Use letras que você tem autorização para disponibilizar.

## Teste local

Na pasta `lyrics-catalog`, com Node.js atual instalado, rode no PowerShell:

```powershell
node import.mjs exemplo.json exemplo.sql
npx wrangler d1 migrations apply nickbar-lyrics --local
npx wrangler d1 execute nickbar-lyrics --local --file exemplo.sql
npx wrangler dev
```

Em outro terminal, teste duas durações para confirmar que a API retorna gravações diferentes:

```powershell
curl.exe "http://127.0.0.1:8787/api/get?track_name=Faixa%20de%20demonstracao&artist_name=NickBar%20Teste&album_name=Exemplos&duration=120"
curl.exe "http://127.0.0.1:8787/api/get?track_name=Faixa%20de%20demonstracao&artist_name=NickBar%20Teste&album_name=Exemplos&duration=153"
```

## Publicar na Cloudflare

1. Na pasta `lyrics-catalog`, rode `npx wrangler login` e `npx wrangler d1 create nickbar-lyrics`. Copie o ID do banco e substitua o valor de teste no campo `database_id` em `wrangler.toml`.
2. Rode `npx wrangler d1 migrations apply nickbar-lyrics --remote` para criar a tabela.
3. Use uma cópia de `exemplo.json` como modelo para cadastrar seu catálogo. Para LRC por palavra, preencha `syncedLyrics` com as marcas de tempo e coloque `"hasWordSync": true`. Para Lyricsfile em YAML, use a propriedade `lyricsfile`. `duration` é a duração da gravação em segundos inteiros.
4. Gere o SQL com `node import.mjs faixas.json faixas.sql`. Importe com `npx wrangler d1 execute nickbar-lyrics --remote --file faixas.sql`. Reimportar a mesma gravação atualiza a letra.
5. Rode `npx wrangler deploy` e copie o endereço HTTPS exibido.

A API de consulta ficará pública no endereço do Worker. Ela retorna a melhor correspondência por título, artista, álbum e duração. O cadastro usa a conta da Cloudflare pelo Wrangler.

## Conectar o NickBar

No `gradle.properties` da raiz do projeto Android, acrescente a URL real e faça o Gradle Sync no Android Studio:

```properties
nickbarLyricsEndpoint=https://nickbar-lyrics.SEUSUBDOMINIO.workers.dev/api/get
```

As letras manuais, embutidas e LRC locais têm prioridade. Na busca online, o NickBar prefere tempos por palavra, depois por linha e depois texto simples. Entre resultados de mesma qualidade, o catálogo próprio tem prioridade sobre o LRCLIB. O Lyrics.ovh é consultado quando as outras fontes não fornecem letra.

Para compilar usando apenas o catálogo próprio, adicione `nickbarUseExternalLyrics=false` ao `gradle.properties`. O cache de fontes externas é separado do cache do D1. **Pesquisar no Google** abre o navegador.
