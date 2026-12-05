#!/bin/bash

# Both stages must succeed: a failed init leaves no gomobile toolchain behind and
# build.sh would then fail with a confusing missing-binary error.
set -euo pipefail

bash buildScript/lib/core/init.sh || { echo "failed to initialise the libcore toolchain" >&2; exit 1; }
bash buildScript/lib/core/build.sh
