## 🎬 BestCine v1.1.41 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.41)
- **Melhorias na pilha de rede do Desktop (Windows, macOS e Linux):**
  - Migração dos clientes HTTP do Desktop para `OkHttp` com resolução de rede aprimorada, trazendo maior estabilidade no carregamento de catálogos, imagens e complementos.
- **Recuperação automática de complementos em redes com limitação temporária (HTTP 429) no Desktop e Android:**
  - Adicionado fallback automático para IPv6 (quando disponível na rede local) caso a rota IPv4/CGNAT da operadora receba limitação temporária (`HTTP 429`) ao consultar complementos externos, com retorno instantâneo em caso de troca ou queda de rota.
- **Melhorias de build no macOS Apple Silicon:**
  - Atualização do ambiente de compilação `arm64` no macOS para manter os pacotes `.dmg` sempre atualizados e estáveis.
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões da conta **BestCine**, **Trakt** e **Simkl** ao atualizar o aplicativo em todas as plataformas (Windows, macOS, Linux, Android e iOS).

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.41.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.41.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.41.dmg`
- **Linux (x64 — AppImage Universal):** `BestCine-Linux-x86_64-1.1.41.AppImage`
- **Linux (x64 — Flatpak Oficial):** `BestCine-Linux-x86_64-1.1.41.flatpak`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.41.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.41.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
