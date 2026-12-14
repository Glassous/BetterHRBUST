module github.com/Glassous/BetterHRBUST/desktop

go 1.27.3

tool github.com/egoist/mygo/cmd/mygo

require (
	github.com/Glassous/BetterHRBUST/core v0.0.0
	github.com/Glassous/mygo-liquid-glass v0.0.0-20261214120534-c6b9e5cc0d94
	github.com/egoist/mygo v0.10.1-0.20261126131133-611bbf74402f
	github.com/imicola/mygo-md3e v0.2.1
	go.digitalxero.dev/rpm v0.3.4
	golang.org/x/image v0.46.0
	golang.org/x/sys v0.48.0
)

require (
	github.com/ProtonMail/go-crypto v1.4.1 // indirect
	github.com/cloudflare/circl v1.6.2 // indirect
	github.com/ebitengine/purego v0.11.1 // indirect
	github.com/go-text/typesetting v0.3.5 // indirect
	github.com/klauspost/compress v1.18.6 // indirect
	github.com/ulikunitz/xz v0.5.15 // indirect
	golang.org/x/crypto v0.57.0 // indirect
	golang.org/x/net v0.59.0 // indirect
	golang.org/x/text v0.43.0 // indirect
)

replace github.com/Glassous/BetterHRBUST/core => ../core
