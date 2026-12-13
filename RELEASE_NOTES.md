## 🎬 BestCine v1.1.27 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.27)
- **Sincronização de `🕒 Recém assistidos` na aba TV entre dispositivos:**
  - Os **10 últimos canais de TV assistidos** agora sincronizam automaticamente pela sua conta entre todos os dispositivos (Windows, macOS, Linux, Android, iOS e Smart TVs), preservando a ordem do canal mais recente no topo sem um aparelho sobrescrever o histórico do outro.
- **Guia *Jogos de hoje* aprimorado e com categorias dinâmicas:**
  - Nova aba/categoria **🏐 Vôlei** e cobertura ampliada de partidas e eventos esportivos ao vivo (incluindo mais campeonatos de basquete, vôlei e futebol), com carregamento dinâmico das categorias de esportes e fallback automático.
  - Reconhecimento de grade/EPG ampliado para mais canais de esportes e streaming (`Prime Video`, `Disney+`, `Paramount+`, `Max` e `Apple TV+`).
- **Correção do avanço automático de episódios em cascata no DLNA:**
  - A seleção automática do próximo episódio via DLNA agora respeita estritamente o mesmo provedor e protocolo em reprodução, evitando pular de fontes HTTP diretas para fontes P2P/externas.
  - Detecção de idioma refinada para manter rigorosamente **Dublado** sem trocar indevidamente para **Legendado** (corrigindo falsos positivos de etiquetas `Multi`, `Dual Audio` sem indicação de áudio em português e bandeiras isoladas de legenda externa).
  - Corrigida condição de corrida ao aguardar o carregamento das fontes do próximo episódio antes de iniciar o envio para a TV.
- **Atualização automática mais fluida no Windows:**
  - O atualizador interno do Windows agora executa o instalador `.msi` em modo passivo (apenas a confirmação de permissão do sistema + barra de progresso, sem telas de *Avançar / Concluir*) e **reabre o BestCine automaticamente** ao finalizar *(entra em vigor a partir da próxima atualização após instalar a v1.1.27)*.
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões de **Trakt**, **Simkl** e **Conta Nuvio** ao atualizar o aplicativo em todas as plataformas (Windows, macOS, Linux, Android e iOS).

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.27.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.27.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.27.dmg`
- **Linux (x64):** `BestCine-Linux-x86_64-1.1.27.AppImage`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.27.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.27.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
