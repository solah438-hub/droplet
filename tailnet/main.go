// The private pipes carry node state and an ephemeral local bridge capability.
// The TLS session itself always terminates at Droplet PC.
package main

import (
	"context"
	"crypto/rand"
	"crypto/subtle"
	"encoding/hex"
	"fmt"
	"io"
	"net"
	"net/netip"
	"os"
	"runtime"
	"time"

	"tailscale.com/tsnet"
)

func main() {
	if len(os.Args) != 3 {
		return
	}
	mobile := runtime.GOOS == "android"
	name := "droplet-pc"
	if mobile {
		name = "droplet-phone"
		if dns, err := netip.ParseAddr(os.Args[2]); err == nil {
			net.DefaultResolver = &net.Resolver{PreferGo: true, Dial: func(ctx context.Context, network, address string) (net.Conn, error) {
				return (&net.Dialer{}).DialContext(ctx, network, net.JoinHostPort(dns.String(), "53"))
			}}
		}
	}
	s := &tsnet.Server{Dir: os.Args[1], Hostname: name, Logf: func(string, ...any) {}, UserLogf: func(string, ...any) {}}
	go func() { io.Copy(io.Discard, os.Stdin); os.Exit(0) }()
	if err := s.Start(); err != nil {
		fmt.Println("StartupError")
		return
	}
	defer s.Close()
	lc, err := s.LocalClient()
	if err != nil {
		return
	}
	var listener net.Listener
	var key [32]byte
	if mobile {
		rand.Read(key[:])
		listener, err = net.Listen("tcp4", "127.0.0.1:0")
		if err != nil {
			return
		}
		fmt.Printf("Bridge %d %s\n", listener.Addr().(*net.TCPAddr).Port, hex.EncodeToString(key[:]))
		go serve(listener, s, key, os.Args[2])
	}
	last := ""
	for {
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		status, err := lc.StatusWithoutPeers(ctx)
		cancel()
		line := "Connecting"
		if err == nil {
			line = status.BackendState
			if status.AuthURL != "" {
				line = "Login " + status.AuthURL
			}
			if status.BackendState == "Running" {
				if listener == nil {
					listener, err = s.Listen("tcp", ":46328")
					if err != nil {
						return
					}
					go serve(listener, s, key, os.Args[2])
				}
				for _, ip := range status.TailscaleIPs {
					if ip.Is4() {
						line = "Running " + ip.String()
						break
					}
				}
			}
		}
		if line != last {
			fmt.Println(line)
			last = line
		}
		time.Sleep(2 * time.Second)
	}
}

func serve(l net.Listener, s *tsnet.Server, key [32]byte, port string) {
	slots := make(chan struct{}, 32)
	for {
		c, err := l.Accept()
		if err != nil {
			os.Exit(1)
		}
		select {
		case slots <- struct{}{}:
		default:
			c.Close()
			continue
		}
		go func() {
			defer func() { <-slots }()
			defer c.Close()
			var peer net.Conn
			var e error
			if runtime.GOOS == "android" {
				c.SetDeadline(time.Now().Add(5 * time.Second))
				addr, ok := target(c, key)
				if !ok {
					return
				}
				c.SetDeadline(time.Time{})
				ctx, cancel := context.WithTimeout(context.Background(), 8*time.Second)
				peer, e = s.Dial(ctx, "tcp", addr)
				cancel()
			} else {
				peer, e = net.DialTimeout("tcp", "127.0.0.1:"+port, 3*time.Second)
			}
			if e != nil {
				return
			}
			defer peer.Close()
			go func() { io.Copy(peer, c); peer.Close() }()
			io.Copy(c, peer)
		}()
	}
}

func target(r io.Reader, key [32]byte) (string, bool) {
	var request [36]byte
	if _, err := io.ReadFull(r, request[:]); err != nil || subtle.ConstantTimeCompare(request[:32], key[:]) != 1 {
		return "", false
	}
	ip := netip.AddrFrom4([4]byte(request[32:]))
	if !netip.MustParsePrefix("100.64.0.0/10").Contains(ip) {
		return "", false
	}
	return net.JoinHostPort(ip.String(), "46328"), true
}
