package main

import (
	"net"
	"os"
	"strings"
	"tailscale.com/net/netmon"
)

// Android restricts netlink access. Kotlin supplies the active link and restarts
// this child on default network changes, retaining its private node identity.
func init() {
	name := os.Getenv("DROPLET_INTERFACE")
	netmon.UpdateLastKnownDefaultRouteInterface(name)
	netmon.RegisterInterfaceGetter(func() ([]netmon.Interface, error) {
		item := netmon.Interface{Interface: &net.Interface{Name: name, Index: 1, MTU: 1500, Flags: net.FlagUp | net.FlagRunning}, AltAddrs: []net.Addr{}}
		for _, s := range strings.Split(os.Getenv("DROPLET_IPS"), ",") {
			if ip, subnet, err := net.ParseCIDR(s); err == nil {
				subnet.IP = ip
				item.AltAddrs = append(item.AltAddrs, subnet)
			}
		}
		return []netmon.Interface{item}, nil
	})
}
