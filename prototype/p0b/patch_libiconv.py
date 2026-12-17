import io

p = '/root/ffmpeg-kit-next/scripts/android/libiconv.sh'
t = io.open(p, encoding='utf-8').read()
t = t.replace('".gitmodules || return 1', '".gitmodules || true')
t = t.replace('if [[ ! -d "${BASEDIR}"/src/"${LIB_NAME}"/gnulib ]]; then', 'if false; then')
t = t.replace('autogen.sh || return 1', 'autogen.sh || true')
io.open(p, 'w', encoding='utf-8').write(t)
print('patched:', 'if false' in t, 'true-count:', t.count('|| true'))
