## 🎬 BestCine v1.1.23 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.23)
- **Transmissão DLNA — Próximo Episódio (Manual + Automático opcional com cascata inteligente):**
  - Novo botão **Próximo (`T1E2`)** e alternador **Auto: OFF/ON** (desligado por padrão) diretamente no controle remoto DLNA e na mini-barra de transmissão.
  - **Seleção inteligente em cascata:** ao avançar de episódio, busca primeiro a **mesma fonte exata**; na ausência dela, escolhe **outra fonte na mesma resolução e mesmo idioma**; se não existir na mesma resolução, **desce degrau por degrau** (`4K → 1080p → 720p → 480p`) mantendo rigorosamente o mesmo idioma (**nunca** troca Dublado ↔ Legendado, incluindo detecção correta de `"Legendado PT-BR"`).
  - Preserva a fonte/resolução original preferida para retornar a ela nos episódios seguintes; caso só exista o idioma oposto, abre o seletor manual de fontes.
  - Compatível com fontes **HTTP, Debrid e P2P** no DLNA (protegendo a sessão P2P ativa enquanto a TV reproduz) e detector conservador de fim de episódio para evitar avanços acidentais em pausas ou seeks.
- **Filtros rápidos de fontes por título + acabamento Glass leve:**
  - Os filtros rápidos de resolução, idioma e tipo agora são salvos separadamente por filme ou série, evitando que o filtro de um título afete outros.
  - Novo estilo visual translúcido leve (sem blur pesado em GPU), preservando fluidez em Desktop e dispositivos móveis.
- **Continuidade de legenda externa em séries:**
  - Mantida a seleção de legenda externa ao trocar de episódio dentro da mesma série.
- **Seção “Jogos de Hoje” aprimorada:**
  - Ampliação da leitura da programação EPG e filtragem para exibir apenas partidas com canais reproduzíveis.
- **Manutenção de cache P2P (Desktop e Android):**
  - Limpeza aprimorada de arquivos esparsos e residuais do cache P2P para reduzir o uso de armazenamento.
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões de **Trakt**, **Simkl** e **Conta Nuvio** ao atualizar o aplicativo em todas as plataformas.

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.23.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.23.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.23.dmg`
- **Linux (x64):** `BestCine-Linux-x86_64-1.1.23.AppImage`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.23.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.23.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
