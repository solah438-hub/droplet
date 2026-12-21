package main

import (
	"bytes"
	"testing"
)

func TestBridge(t *testing.T) {
	var key [32]byte
	key[0] = 1
	for _, tc := range []struct {
		ip    []byte
		valid bool
	}{
		{[]byte{100, 64, 1, 2}, true}, {[]byte{100, 127, 255, 255}, true},
		{[]byte{100, 128, 0, 0}, false}, {[]byte{127, 0, 0, 1}, false}, {[]byte{100}, false},
	} {
		r := bytes.NewReader(append(key[:], tc.ip...))
		addr, ok := target(r, key)
		if ok != tc.valid || (ok && addr[len(addr)-6:] != ":46328") {
			t.Fatal(addr, tc)
		}
	}
	if _, ok := target(bytes.NewReader(append(make([]byte, 32), 100, 64, 1, 2)), key); ok {
		t.Fatal("wrong capability accepted")
	}
}
