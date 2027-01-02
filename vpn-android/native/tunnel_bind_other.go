//go:build !windows

package main

import "golang.zx2c4.com/wireguard/conn"

func newTunnelBind() conn.Bind { return conn.NewDefaultBind() }
