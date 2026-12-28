## 🎬 BestCine v1.1.39 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.39)
- **Compatibilidade Linux AppImage (Fedora, Silverblue, Bazzite e demais distros sem sndio/JACK):**
  - Corrigido o empacotamento do `BestCine-Linux-x86_64-1.1.39.AppImage` para embutir `libsndio` e `libjack` como fallback dentro do próprio AppImage, eliminando falhas de carregamento do player nativo (`libmpv`) em distribuições Linux que não vêm com essas bibliotecas instaladas no sistema.
- **Alinhamento de versão com o ecossistema BestCine:**
  - Mantidos todos os aprimoramentos recentes dos 6 ícones oficiais **BestCine (Monograma BC Coroado)**, troca dinâmica de ícone no Desktop e suporte a preferências de provedores por perfil (`X-BestCine-Profile`).
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões da conta **BestCine**, **Trakt** e **Simkl** ao atualizar o aplicativo em todas as plataformas (Windows, macOS, Linux, Android e iOS).

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.39.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.39.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.39.dmg`
- **Linux (x64 — AppImage Universal):** `BestCine-Linux-x86_64-1.1.39.AppImage`
- **Linux (x64 — Flatpak Oficial):** `BestCine-Linux-x86_64-1.1.39.flatpak`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.39.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.39.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
