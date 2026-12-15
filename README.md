# PROFILER Android — v0.1.0 experimental

Aplicativo independente, sem conta, sem servidor próprio e sem integração com assistentes externos. Interface nativa inspirada no conceito de HUD do Watch Dogs, sem recursos gráficos copiados. Android 8.0+ (API 26). Código Java 17 + AndroidX, ML Kit incorporado e Media3. O ZIP é código-fonte, **não é um APK**. Nesta entrega não foi possível compilar ou testar em um dispositivo: o ambiente não tem Android SDK/Gradle e não acessa seus servidores de download.

## Gerar o APK automaticamente pelo GitHub (sem Android Studio)

1. Extraia o ZIP em uma pasta no computador. Crie um repositório vazio no GitHub, privado ou público, sem README inicial. Não envie senhas nem links privados de câmeras ao repositório.
2. Na pasta extraída, abra um terminal. Com Git instalado, execute (substitua USUARIO e REPOSITORIO):

```sh
git init -b main
git add .
git commit -m "Profiler Android v0.1"
git remote add origin https://github.com/USUARIO/REPOSITORIO.git
git push -u origin main
```

Também é possível usar o GitHub Desktop para publicar a pasta inteira como repositório novo. Garanta que `.github/workflows/build-apk.yml` esteja presente no repositório. Se preferir enviar pelo navegador, preserve a estrutura das pastas e crie o workflow nesse caminho caso a pasta oculta não seja enviada.

3. Abra a aba **Actions**, escolha **Compilar PROFILER APK**. O envio para `main` ou `master` inicia o workflow automaticamente; também há o botão **Run workflow**. Verifique o log. Se a execução falhar, o APK não existirá; envie o log para corrigirmos.
4. Após uma execução bem-sucedida, abra a execução e, em **Artifacts**, baixe `PROFILER-APK`. Extraia `app-debug.apk` do ZIP. O APK de teste é assinado automaticamente pelo Android Gradle Plugin com chave de debug.
5. Transfira o APK para o celular, abra pelo gerenciador de arquivos e autorize instalação de apps desconhecidos somente para esse gerenciador se o Android solicitar. Desative essa autorização após instalar. Não desative Play Protect.

A compilação usa os limites de GitHub Actions do seu plano. O app não usa GitHub depois de instalado. APKs de debug de execuções diferentes podem usar chaves diferentes; se a atualização for recusada, desinstalar a versão anterior apaga o catálogo. Uma distribuição estável exige uma chave de assinatura própria e persistente.

## Alternativa: Android Studio

Abra a pasta raiz (a que contém `settings.gradle`). Use JDK 17, SDK 35 e Gradle 8.9. O workflow instala essas ferramentas automaticamente, mas o ZIP não inclui o wrapper binário. Com Gradle 8.9 instalado, execute `gradle :app:assembleDebug`; o resultado esperado está em `app/build/outputs/apk/debug/app-debug.apk`. Também é possível gerar o wrapper com `gradle wrapper --gradle-version 8.9` e então usar `gradlew`.

## Módulos e teste manual

| Módulo | Implementação nesta versão | Teste sugerido |
|---|---|---|
| Visual | CameraX + ML Kit, detecção de objetos genérica, contagem facial local, OCR sob demanda, caixas sobre quadros | Conceder permissão de câmera, apontar para objetos/texto próprios; alternar modos |
| Câmeras | Catálogo manual, reprodução HTTPS HLS/MP4 e RTSP de fontes próprias autorizadas, análise genérica opcional por quadro | Cadastrar uma URL de mídia direta que permita processamento; iniciar/pausar análise |
| Rede | Wi-Fi (SSID, frequência, RSSI, cache sinalizado), contagem BLE por 10 s, informações de interface e gateway da conexão atual | Habilitar Wi-Fi/Bluetooth e localização quando necessária; conceder permissões |
| Mapa | Lista local de coordenadas e abertura de ponto em aplicativo de mapas | Cadastrar latitude e longitude de uma fonte e abrir o ponto |
| Banco local | SharedPreferences privadas, catálogo persistente, remoção individual ou total | Salvar fonte, reiniciar app, apagar fonte |
| Dispositivos | Abre painel HTTPS de equipamento próprio no navegador mediante confirmação | Informar URL HTTPS de um dispositivo que administra |

## Limites reais

- Não há catálogo de câmeras públicas pronto, descoberta de câmeras expostas, reconhecimento de identidades, leitura de placas em transmissões remotas, rastreamento individual ou histórico de detecções. O operador precisa verificar os termos de cada fonte antes de cadastrá-la. A URL deve apontar para a mídia e não uma página de vídeo; transmissões protegidas ou dependentes de cookies/DRM podem não funcionar.
- A classificação padrão do ML Kit é genérica (não é um modelo especializado em carros/pessoas); não há identificação de marca/modelo, contagem confiável de tráfego, detecção de acidentes, nem assistente generativo. A detecção de objetos analisa uma imagem a cada ~800 ms, reduzida a até 640 px de maior dimensão. As caixas são aproximadas, não um rastreador contínuo. A detecção facial apenas conta rostos na câmera local. O OCR é texto genérico na câmera local, sem consulta de identidade.
- O mapa integrado com tiles, inventário ativo da rede própria e automação de equipamentos ainda não estão implementados. O mapa usa um app externo e o controle abre o painel oficial. O scanner não enumera hosts da LAN.
- Não há processamento em segundo plano intencional. O catálogo fica local; nenhum frame é enviado a um servidor pelo código do projeto. O player acessa a fonte cadastrada, e os aplicativos externos abertos podem acessar seus próprios serviços.
- Wi-Fi e BLE dependem de permissões, estado do rádio e restrições de Android; contagens BLE são aproximadas e não representam necessariamente pessoas/dispositivos únicos. Os dados BLE temporários são descartados ao parar. Não são exibidos endereços de terceiros.
- A segurança das URLs e a precisão/desempenho dos modelos precisam ser validadas em dispositivo real. Não salve URLs com tokens sensíveis. A política de rede não permite HTTP aberto. RTSP não criptografado deve ser utilizado somente em rede própria confiável.

## Referências técnicas

- https://developers.google.com/ml-kit/vision/object-detection/android
- https://developers.google.com/ml-kit/vision/face-detection/android
- https://developer.android.com/media/media3/exoplayer
- https://developer.android.com/build/releases/agp-8-7-0-release-notes
