'use strict';
// Stable X.Y.Z -> monotonically increasing Android versionCode.
function versionCode(version) {
  if (!/^(0|[1-9]\d{0,3})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})$/.test(version)) {
    throw new Error('Expected stable X.Y.Z with minor and patch below 1000');
  }
  const [major, minor, patch] = version.split('.').map(Number);
  const code = major * 1000000 + minor * 1000 + patch;
  if (code < 1 || code > 2100000000) throw new Error('Invalid Android versionCode');
  return code;
}
if (require.main === module) console.log(versionCode(process.argv[2]));
module.exports = versionCode;
