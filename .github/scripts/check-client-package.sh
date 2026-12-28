#!/bin/sh
# Refuses an npm package of the client library (aquila-cms/client) that must not be published. The workflow client.yml
# runs it twice:
#
#   .github/scripts/check-client-package.sh source           before the build
#   .github/scripts/check-client-package.sh tarball <file>   on the file that "npm pack" wrote
#
# "source" needs GitHub's GITHUB_REF_NAME and GITHUB_REPOSITORY. The run must be on the branch main, package.json must
# say what the registry needs, and the source of the library must be exactly what the newest release tag holds: the
# package is the library of that release, whatever else has changed since. Its own version may be a later one of the
# same release, such as 0.1.1 after v0.1.0, for a package that had to be made again from an unchanged library.
# "tarball" lets through only the files a site needs, and prints the checksum in the form the registry shows, so that the
# file somebody publishes can be compared with the file that was built here.
#
# Needs the whole history with its tags: check out with "fetch-depth: 0". Needs python3, to read JSON.
set -eu

refuse() {
    printf 'No package: %s\n' "$1" >&2
    exit 1
}

[ $# -ge 1 ] || refuse "say what to check: source, or tarball and the file"
mode=$1
file=
if [ "$mode" = tarball ]; then
    [ $# -eq 2 ] && [ -f "$2" ] || refuse "give the file that was packed"
    file=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
fi
cd "$(dirname "$0")/../.."
client=aquila-cms/client

# Prints one value of the library's package.json, such as "repository.url"; nothing if it is not there.
value() {
    python3 -I - "$client/package.json" "$1" <<'PYTHON'
import json
import sys

found = json.load(open(sys.argv[1], encoding="utf-8"))
for key in sys.argv[2].split("."):
    found = found.get(key) if isinstance(found, dict) else None
if isinstance(found, str):
    print(found)
PYTHON
}

version=$(value version)
printf '%s\n' "$version" | grep -Eqx '[0-9]+\.[0-9]+\.[0-9]+' ||
    refuse "the version in $client/package.json is \"$version\"; a package has a plain version, such as 0.1.0"

case $mode in
source)
    [ "${GITHUB_REF_NAME:-}" = main ] || refuse "this run is on \"${GITHUB_REF_NAME:-}\". Run it on the branch main."
    expect() {
        [ "$(value "$1")" = "$2" ] || refuse "$1 in $client/package.json is \"$(value "$1")\", and must be \"$2\""
    }
    expect name @aquila-cms/client
    expect license Apache-2.0
    expect publishConfig.access public
    expect repository.url "git+https://github.com/${GITHUB_REPOSITORY:-}.git"
    expect repository.directory "$client"
    # The registry would show it to everybody. The project is the author.
    if grep -q '"author"' "$client/package.json"; then
        refuse "$client/package.json names an author; take the field out"
    fi
    tag=$(git describe --tags --abbrev=0 --match 'v[0-9]*' HEAD 2> /dev/null) ||
        refuse "no release tag, such as v0.1.0, lies behind this commit. The package is the library as a release has it."
    release=${tag#v}
    printf '%s\n' "$release" | grep -Eqx '[0-9]+\.[0-9]+\.[0-9]+' || refuse "the newest tag behind this commit is $tag, which is not a release"
    if [ "${version%.*}" != "${release%.*}" ] || [ "${version##*.}" -lt "${release##*.}" ]; then
        refuse "the version is $version, but the newest release is $tag. A package of that release is $release or a later ${release%.*} version."
    fi
    git diff --quiet "$tag" HEAD -- "$client/src" ||
        refuse "$client/src differs from the tag $tag. A changed library waits for the next release."
    cmp -s LICENSE "$client/LICENSE" || refuse "$client/LICENSE differs from LICENSE; copy it again"
    echo "The source of $(value name) $version is what the tag $tag holds."
    ;;
tarball)
    name=$(basename "$file")
    [ "$name" = "aquila-cms-client-$version.tgz" ] ||
        refuse "the file is $name, but version $version is packed as aquila-cms-client-$version.tgz"
    entries=$(tar -tzf "$file")
    for entry in $entries; do
        case $entry in
            package/package.json | package/README.md | package/LICENSE) ;;
            *) printf '%s\n' "$entry" | grep -Eqx 'package/dist/[A-Za-z]+\.(js|d\.ts)' ||
                refuse "$entry is in the package, and only package.json, README.md, LICENSE and the built files in dist belong there" ;;
        esac
    done
    for needed in package/package.json package/README.md package/LICENSE package/dist/index.js package/dist/index.d.ts; do
        printf '%s\n' "$entries" | grep -Fqx "$needed" || refuse "$needed is not in the package"
    done
    tar -xzOf "$file" package/LICENSE | cmp -s - LICENSE || refuse "the LICENSE in the package differs from LICENSE"
    tar -xzOf "$file" package/package.json | cmp -s - "$client/package.json" ||
        refuse "the package.json in the package differs from $client/package.json"
    readme=$(tar -xzOf "$file" package/README.md)
    # Everybody reads this page on the registry's site. Up to the part for people who work on the library, it must not
    # send a reader to a checkout.
    if printf '%s\n' "$readme" | sed '/^## Working on this library$/,$d' | grep -Fq 'file:../'; then
        refuse "the README tells a reader to link the package from a checkout"
    fi
    if printf '%s\n' "$readme" | grep -Fq 'docs.aquila-cms.dev'; then
        refuse "the README names the documentation site, which this version must not"
    fi
    python3 -I - "$file" <<'PYTHON'
import base64
import hashlib
import os
import sys

data = open(sys.argv[1], "rb").read()
print(os.path.basename(sys.argv[1]))
print(f"size: {len(data)} bytes")
print("integrity: sha512-" + base64.b64encode(hashlib.sha512(data).digest()).decode())
PYTHON
    ;;
*)
    refuse "\"$mode\" is neither source nor tarball"
    ;;
esac
