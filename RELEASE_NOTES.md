## 🎬 BestCine v1.1.26 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.26)
- **Aba TV — `🕒 Recém assistidos` (10 últimos canais):**
  - Nova categoria fixa logo abaixo de **★ Favoritos**, exibindo sempre os **10 últimos canais assistidos** em ordem do mais recente para o mais antigo (salvos localmente por perfil em Windows, macOS, Linux, Android e iOS).
- **Abertura instantânea da aba TV no Android (otimização dos *Jogos de hoje*):**
  - Pré-indexação única da lista de canais e linhas de EPG e movimentação da filtragem de jogos disponíveis para execução em segundo plano (`Dispatchers.Default`), eliminando o travamento da interface ao abrir a aba TV ou sincronizar os jogos do dia.
- **Transmissão DLNA mais estável em filmes e séries (Windows, macOS, Linux, Android e iOS):**
  - Monitor de estado aprimorado para ignorar falsos sinais transitórios de `STOPPED` ou `ERROR_OCCURRED` enquanto o proxy local ainda estiver transferindo dados para a TV ou o tempo de reprodução continuar avançando, evitando desconexões inesperadas no meio do filme ou episódio (mantendo detecção rápida de erro de codec no início e conclusão natural no final).
  - Proxy HTTP local de VOD reforçado com `readTimeout` ampliado para `90s`, até `30` tentativas de retomada transparente por `Range` (inclusive em respostas sem `Content-Length`) e fallback imediato para a URL original caso um redirecionamento expire.
- **Persistência da ordem dos catálogos da Home no PC:**
  - Corrigido o problema que fazia a ordem personalizada dos catálogos na tela inicial voltar ao padrão após reiniciar ou atualizar o aplicativo no computador.
- **Sincronização da biblioteca Trakt (PC → TVs e iOS):**
  - Corrigida a sincronização de adições e remoções na biblioteca do Trakt a partir do PC para refletir corretamente nos demais dispositivos.
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões de **Trakt**, **Simkl** e **Conta Nuvio** ao atualizar o aplicativo em todas as plataformas (Windows, macOS, Linux, Android e iOS).

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.26.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.26.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.26.dmg`
- **Linux (x64):** `BestCine-Linux-x86_64-1.1.26.AppImage`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.26.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.26.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
