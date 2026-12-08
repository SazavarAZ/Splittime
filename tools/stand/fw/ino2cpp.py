# .ino → .cpp: убрать #include библиотек, добавить прототипы (как делает Arduino IDE).
import re, sys
src = ''.join(open(f).read() + '\n' for f in sys.argv[2:])
src = re.sub(r'^\s*#include\s*<[^>]+>\s*$', '', src, flags=re.M)
protos = []
pat = re.compile(r'^((?:static\s+)?(?:const\s+)?(?:unsigned\s+)?[A-Za-z_][\w:<>]*[\s\*&]+)([A-Za-z_]\w*)\s*\(([^;{}]*)\)\s*\{', re.M)
def strip_defaults(args):
    out, depth, cur = [], 0, ''
    for ch in args:
        if ch in '(<': depth += 1
        if ch in ')>': depth -= 1
        if ch == ',' and depth == 0: out.append(cur); cur = ''
        else: cur += ch
    out.append(cur)
    return ','.join(re.sub(r'\s*=\s*[^=].*$', '', a) for a in out)
def repl(m):
    ret, name, args = m.group(1), m.group(2), m.group(3)
    if ret.strip() in ('else', 'return', 'if', 'while', 'for', 'switch', 'case', 'do') or name in ('if','while','for','switch'):
        return m.group(0)
    protos.append(f'{ret}{name}({args});')
    return f'{ret}{name}({strip_defaults(args)}) {{'
first = pat.search(src)
while first and (first.group(1).strip() in ('else','return') ): first = pat.search(src, first.end())
head, tail = src[:first.start()], src[first.start():]
body = head + '\n//PROTOS\n' + pat.sub(repl, tail)
# прототипы без повторных умолчаний: если функция уже объявлена в исходнике с умолчаниями — оставить её объявление
open(sys.argv[1], 'w').write('#include "host.h"\n' + body.replace('//PROTOS', '\n'.join(protos), 1))
