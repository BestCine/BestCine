## 🎬 BestCine v1.1.22 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.22)
- **Implementação do nosso sistema de Multi-Telas em Redes Diferentes:**
  - Mais liberdade para assistir onde e como quiser: agora o ecossistema conta com suporte configurável a múltiplas telas simultâneas mesmo em **redes e locais diferentes** (como assistir em casa, no celular pela rede móvel ou em outra residência ao mesmo tempo), mantendo múltiplos aparelhos no mesmo Wi-Fi compartilhando a mesma vaga com fluidez e proteção automática proporcional à quantidade de telas liberadas.
- **Correção no Proxy DoH local para fluxos HLS (`.m3u8` / `.txt` / sem extensão):**
  - Corrigida a detecção e reescrita de playlists no proxy DoH do Computador (Windows, macOS e Linux): agora playlists `#EXTM3U` entregues com extensão `.txt`, caminhos sem extensão ou `Content-Type: text/plain` (mesmo com BOM UTF-8) são identificadas pelos primeiros bytes do stream via `mark/reset`, mantendo os cabeçalhos obrigatórios e a resolução DoH em todas as sub-playlists e segmentos sem carregar vídeo na memória.
- **Correção visual na tela de atualização:**
  - Removido o corte de texto (`...`) no rodapé do modal de novidades e atualizações, exibindo integralmente os créditos GPL-3.0 e informações da versão em todas as plataformas.
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões de **Trakt**, **Simkl** e **Conta Nuvio** ao atualizar o aplicativo em todas as plataformas.

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.22.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.22.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.22.dmg`
- **Linux (x64):** `BestCine-Linux-x86_64-1.1.22.AppImage`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.22.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.22.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
