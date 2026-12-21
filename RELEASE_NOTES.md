## 🎬 BestCine v1.1.35 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.35)
- **Mais fluidez na Tela Inicial (Android, iOS, Windows, macOS e Linux):**
  - Selos nativos nos pôsteres reescritos para usar um único texto estilizado por card e cache interno, reduzindo significativamente o custo de layout durante rolagens rápidas.
  - Eliminadas assinaturas redundantes de estado e recomposições desnecessárias nas fileiras da Home em todas as plataformas.
  - No Android: removido wrapper de hover exclusivo de desktop nos pôsteres e configurado cache dedicado de memória/disco e transição mais ágil no carregador de imagens.
- **Novo visual de vidro translúcido no painel lateral de Fontes (Desktop):**
  - Painel lateral mais leve e translúcido sem bordas rígidas, seletor superior limpo sem contornos extras, remoção das linhas divisórias entre fontes e botão de reprodução em destaque com ação de download discreta.
- **Novo design de Episódios e Fontes no Celular (Android & iOS):**
  - Seção de episódios redesenhada sem caixa cinza fechada: cabeçalho limpo com título, contador, seletor em pílula de temporada e busca recolhível na lupa.
  - Cards arredondados individuais tanto para episódios (com miniatura maior, selo de episódio, barra de progresso, nota e sinopse) quanto para a lista de fontes na folha inferior, mantendo consistência visual no mobile.
- **Continuar Assistindo unificado (Desktop e Mobile):**
  - Ao tocar em um filme ou episódio no *Continuar Assistindo* (com reprodução manual), o aplicativo agora abre diretamente a tela de Detalhes já exibindo o painel/folha de fontes daquele item com o indicador **`Retomar de XX:XX`**.
- **Correção nos Favoritos da TV ao Vivo:**
  - Corrigido o comportamento em que canais removidos dos favoritos pelo painel web ou por outro aparelho reapareciam ao reabrir o aplicativo; agora o estado salvo na nuvem é respeitado integralmente.
- **Identidade visual na Biblioteca:**
  - Corrigido o rótulo da biblioteca local no seletor de listas para **`Biblioteca BestCine`**.
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões da conta **BestCine**, **Trakt** e **Simkl** ao atualizar o aplicativo em todas as plataformas (Windows, macOS, Linux, Android e iOS).

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.35.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.35.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.35.dmg`
- **Linux (x64 — AppImage Universal):** `BestCine-Linux-x86_64-1.1.35.AppImage`
- **Linux (x64 — Flatpak Oficial):** `BestCine-Linux-x86_64-1.1.35.flatpak`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.35.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.35.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
