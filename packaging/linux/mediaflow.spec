%global debug_package %{nil}
%global __os_install_post %{nil}
%global _build_id_links none
%global _binary_payload w6.xzdio

Name:           mediaflow
Version:        %{versao_mediaflow}
Release:        %{revisao_mediaflow}
Summary:        Gerenciador local de mídia
# MIT para o MediaFlow. As licenças vinculadas estão no inventário terceiros.md.
License:        MIT AND LicenseRef-Bundled-Third-Party
Source0:        mediaflow-payload.tar
ExclusiveArch:  x86_64
AutoReqProv:    no
Requires:       /bin/sh
Requires:       coreutils
Requires:       glibc >= 2.35
Requires:       libstdc++
Recommends:     xdg-utils

%description
Gerenciador local de mídia com interface no navegador padrão.
Inclui seu próprio motor de mídia.

%install
mkdir -p "%{buildroot}"
tar -xf "%{SOURCE0}" -C "%{buildroot}"

%files
%defattr(-,root,root,-)
/usr/bin/mediaflow
/usr/lib/mediaflow/
/usr/share/applications/mediaflow.desktop
/usr/share/metainfo/io.github.jczarf.MediaFlow.metainfo.xml
/usr/share/icons/hicolor/scalable/apps/mediaflow.svg
%dir /usr/share/doc/mediaflow
%license /usr/share/doc/mediaflow/terceiros.md
%license /usr/share/doc/mediaflow/MediaFlow-MIT.txt
%license /usr/share/doc/mediaflow/copyright
