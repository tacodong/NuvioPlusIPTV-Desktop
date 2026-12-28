# OpenVPN 2 on macOS and Linux

A separate program for profiles that need OpenVPN 2 fragmentation. OpenVPN 3 stays the default, and a
rejected login or a failed connection never switches engine.

`../../ci/build-desktop-vpn.sh` applies `unix-pipes.patch` to OpenVPN 2.7.9
(`7b60c2aa34992639691e3a2d651fe27301e2e9d5`) and links it to the same pinned mbed TLS as OpenVPN 3.

The patch follows GHBarker's `../windows/windows-pipes.patch`. Packets, the negotiated address and the
resolvers travel over two inherited pipes, and the profile arrives on standard input. The engine refuses
to start without a null interface, `--route-noexec` and `--ifconfig-noexec`, so it never changes the
computer's network settings and needs no administrator rights. It ends when either pipe closes. A server
that asks for encrypted or per-domain DNS is refused, because the private network stack cannot honour it.

The program is GPL-2.0-only with OpenVPN's linking exceptions. The build script writes the matching
patched source archive and the notices next to the binaries; ship them together.
