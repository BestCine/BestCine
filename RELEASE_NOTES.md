## 🎬 BestCine v1.1.24 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.24)
- **Transmissão DLNA — Retomar de onde parou (“Continuar assistindo”):**
  - Ao transmitir filmes ou episódios já iniciados para a Smart TV via DLNA, o aplicativo agora lê automaticamente o progresso salvo e posiciona a reprodução na TV no ponto onde você parou.
  - Sincronização segura com confirmação do estado `PLAYING` na TV e verificação de `Seek` com até 3 tentativas (modo fail-safe caso a TV ou a fonte não aceite avanço inicial, sem travar nem interromper o vídeo).
  - Salvamento periódico de progresso (~30s) durante a transmissão DLNA agora ativo também para **filmes** (além de séries e episódios).
- **Transmissão DLNA — Detecção automática de erro de codec/formato e encerramento na TV:**
  - Novo monitoramento contínuo de `GetTransportInfo` (`CurrentTransportState` e `CurrentTransportStatus`) para **TV Ao Vivo**, **Filmes** e **Séries**.
  - Quando a Smart TV rejeita um vídeo por formato ou codec não suportado (`ERROR_OCCURRED` ou queda para `STOPPED`/`NO_MEDIA_PRESENT` antes de estabilizar), o BestCine encerra automaticamente o estado **"Transmitindo / ATIVA"**, libera o proxy local e exibe um aviso claro no modal de transmissão.
  - Detecta também quando a reprodução é encerrada pelo controle remoto da TV ou chega ao fim naturalmente, desconectando a transmissão e salvando o progresso.
  - Proteções anti-falso-positivo durante carregamento (`TRANSITIONING`), pausas (`PAUSED_PLAYBACK`), janela inicial e operações de `Seek`, preservando integralmente o avanço automático de próximo episódio.
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões de **Trakt**, **Simkl** e **Conta Nuvio** ao atualizar o aplicativo em todas as plataformas (Windows, macOS, Linux, Android e iOS).

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.24.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.24.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.24.dmg`
- **Linux (x64):** `BestCine-Linux-x86_64-1.1.24.AppImage`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.24.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.24.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
