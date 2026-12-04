#!/bin/bash
set -e

source "buildScript/init/env.sh"
ENV_NB4A=1
source "buildScript/lib/core/get_source_env.sh"
PATCH_DIR=$(realpath "patches")
pushd ..

# The upstream of this client ships private forks of sing-box / sing-vmess / libneko /
# MasterDnsVPN. Those forks are published as patches on top of public upstream commits, so the
# sources are reconstructed here instead of cloning private repositories.
fetch() {
    local dir=$1 url=$2 sha=$3 patch=$4
    if [ ! -d "$dir" ]; then
        git init -q "$dir"
        git -C "$dir" remote add origin "$url"
        git -C "$dir" fetch -q --depth 1 origin "$sha"
        git -C "$dir" checkout -q FETCH_HEAD
        if [ -n "$patch" ]; then
            git -C "$dir" apply --whitespace=nowarn "$patch"
        fi
    fi
}

fetch sing-box https://github.com/SagerNet/sing-box "$COMMIT_SING_BOX" "$PATCH_DIR/sing-box.patch"
git -C sing-box fetch -q --tags --depth 1 origin || true
fetch sing-vmess https://github.com/starifly/sing-vmess "$COMMIT_SING_VMESS" "$PATCH_DIR/sing-vmess.patch"
fetch libneko https://github.com/starifly/libneko "$COMMIT_LIBNEKO" "$PATCH_DIR/libneko.patch"
fetch MasterDnsVPN-plus https://github.com/masterking32/MasterDnsVPN "$COMMIT_MASTERDNS" "$PATCH_DIR/MasterDnsVPN.patch"
fetch amneziawg-go https://github.com/amnezia-vpn/amneziawg-go "$COMMIT_AMNEZIA" "$PATCH_DIR/amneziawg-go.patch"
fetch utls https://github.com/metacubex/utls "$COMMIT_UTLS" "$PATCH_DIR/utls.patch"
fetch byedpi https://github.com/hufrea/byedpi "$COMMIT_BYEDPI" "$PATCH_DIR/byedpi/0001-byedpi-jni-api.patch"

popd
