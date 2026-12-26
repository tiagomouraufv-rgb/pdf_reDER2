# Nuvem da Tia Ruth

App Android que recolhe fotos, vídeos e documentos de um celular e guarda em um segundo celular, em casa, sem servidor de ninguém no meio. É um aplicativo só: na primeira abertura a pessoa escolhe se aquele é o celular que ela usa ou o que vai guardar.

- **Instalar:** baixe o `.apk` mais novo em [Releases](../../releases/latest).
- **Conexão:** TLS 1.3 com certificado dos dois lados. As chaves nascem no cofre do Android de cada celular e um conhece o outro pelo QR code.
- **Arquivos guardados:** pastas comuns, `Tipo / Estilo / Mês`, legíveis em qualquer computador. Não são cifrados no cartão de memória.
- **Análise das fotos:** feita no próprio celular (Google ML Kit); nenhuma foto é enviada para isso.

## Código

- `app/src/main/java/.../nucleo`: conexão, armazenamento e regras, sem nada do Android. Testes em `app/src/test`.
- `app/src/main/java/...`: a parte Android. Teste de ponta a ponta em `app/src/androidTest`.
- `app/src/main/assets/web`: as telas.

Para lançar uma versão: suba `versionCode` e `versionName` em `app/build.gradle`, escreva `novidades.txt` e envie. O GitHub testa, assina e publica.

Fontes Fredoka e Nunito sob a licença SIL Open Font 1.1.
