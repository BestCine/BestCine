## 🎬 BestCine v1.1.32 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.32)
- **Isolamento de Addons em Perfis Secundários:**
  - Corrigido o bug em que perfis secundários com a opção *"Usar addons do perfil principal"* desativada ainda herdavam addons configurados no perfil principal.
  - Adicionado o controle *"Usar addons do perfil principal"* na tela de edição do perfil secundário, com recarregamento automático da Tela Inicial ao alterar a preferência.
- **Watch Party — Avisos de Sala no Chat:**
  - Eventos de entrada, saída e remoção de participantes (`"Fulano entrou na sala"`, `"Fulano saiu da sala"`, etc.) passam a ser exibidos centralizados em estilo discreto (pílula de sistema), sem incrementar o contador de mensagens não lidas.
- **Player da Aba TV ao Vivo (Controles e Reconexão):**
  - **Windows, macOS e Linux:** corrigido o bug em que passar o mouse sobre o vídeo às vezes deixava os controles ocultos, mantendo o overlay visível ao passar pelos botões e sincronizando Play/Pause.
  - **Todas as plataformas:** reconexão automática com backoff quando uma transmissão ao vivo encerra por fim de buffer/EOF, alternando para a próxima fonte após falhas consecutivas ou tentando novamente quando há apenas uma fonte (sem interferir em pausa manual ou DLNA).
- **Controle Parental Reforçado e "Ver todos" (`>`) em Português (PT-BR):**
  - Ao clicar em **`>`** (*Ver todos*) em **Filmes Populares** e **Séries Populares**, a grade agora é carregada em **Português (PT-BR)** respeitando a classificação etária configurada no perfil.
  - Refinado o filtro para perfis até 10 anos (exigindo selo etário ou gênero infantil/família compatível nos catálogos e priorizando séries *Kids/Família*, evitando animações adultas).
- **Curadoria de Catálogos Estilo Streaming Brasil:**
  - Padronização dos idiomas e filtros de qualidade nos catálogos e gêneros (removendo programas de entrevistas, noticiários, realities e novelas diárias nas grades principais de séries, mantendo filmes e séries relevantes).
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões da conta **BestCine**, **Trakt** e **Simkl** ao atualizar o aplicativo em todas as plataformas (Windows, macOS, Linux, Android e iOS).

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.32.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.32.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.32.dmg`
- **Linux (x64):** `BestCine-Linux-x86_64-1.1.32.AppImage`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.32.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.32.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
