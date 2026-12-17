## 🎬 BestCine v1.1.31 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.31)
- **Novo Visual de Entrada (Login e Seleção de Perfis):**
  - Telas de login e seleção de perfis renovadas com fundo animado leve **White Plexus**, acabamento em vidro acetinado (*satin glass*) e botão de login com ícone oficial colorido do Google.
- **Seleção de Perfis Corrigida no Primeiro Login (Todas as Plataformas):**
  - Em instalações novas no Android, iOS, Windows, macOS e Linux, o aplicativo agora aguarda sincronizar os perfis da conta antes de abrir a tela principal, exibindo **"Quem está assistindo?"** já no primeiro acesso sempre que houver múltiplos perfis ou PIN configurado.
  - Evita reaproveitar cache local ao alternar entre contas distintas no mesmo dispositivo.
- **Aba TV ao Vivo Mais Rápida e Fluida:**
  - Navegação instantânea entre grupos com índice pré-agrupado por categoria, rolagem automática para o topo ao trocar de grupo e gravação de favoritos/recentes fora da thread de interface.
  - Isolamento do temporizador do player embutido para reduzir recomposições durante a reprodução.
  - Setas permanentes `‹` e `›` no seletor de fontes no Desktop (suavemente desabilitadas nos extremos para evitar cliques acidentais).
- **Transmissão DLNA (TV ao Vivo) Muito Mais Estável:**
  - Corrigido o vazamento de conexão HTTP (`CloseWait`) durante streams HLS e adicionado keepalive paralelo com pacotes MPEG-TS NULL para evitar quedas por inatividade (*"Verificar conexão de rede"*) em Smart TVs (Samsung, LG e compatíveis) no Desktop, Android e iOS.
  - Melhorada a tolerância para segmentos longos, detecção real de falha por segmento e renovação automática da sessão de mídia.
- **Catálogos e Descoberta 100% em Português (PT-BR):**
  - Removidos os catálogos redundantes em inglês (`Popular`, `New` e `Featured`) no menu *Descobrir* e na tela inicial quando os catálogos nativos em português estão ativos, mantendo a busca e metadados intactos.
  - Adicionado o catálogo **Lançamentos Recentes** em PT-BR também para **Séries** no menu *Descobrir*.
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões da conta **BestCine**, **Trakt** e **Simkl** ao atualizar o aplicativo em todas as plataformas (Windows, macOS, Linux, Android e iOS).

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.31.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.31.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.31.dmg`
- **Linux (x64):** `BestCine-Linux-x86_64-1.1.31.AppImage`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.31.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.31.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
