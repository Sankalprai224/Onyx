#!/usr/bin/env bash
# Builds Onyx for Windows (the PC app, no console window) and for this machine (for -dry testing).
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p ../dist
go vet ./...
go test ./...
# rsrc_windows_amd64.syso carries the icon and version info. Remake it after changing the icon:
#   go install github.com/tc-hib/go-winres@latest
#   go-winres simply --arch amd64 --out rsrc --manifest gui --icon ../branding/padlink.ico --product-name Onyx \
#     --file-description "Onyx: phone as a game controller" --product-version 1.4.0 --file-version 1.4.0 --original-filename Onyx.exe
GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -ldflags='-s -w -H windowsgui' -o ../dist/Onyx.exe .
go build -trimpath -ldflags='-s -w' -o ../dist/onyx-linux .
rm -f ../dist/padrecv.exe ../dist/padrecv
ls -la ../dist
