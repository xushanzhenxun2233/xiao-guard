import sys
import zipfile

base, dex, out = sys.argv[1], sys.argv[2], sys.argv[3]
with open(base, 'rb') as f:
    data = f.read()
with open(out, 'wb') as f:
    f.write(data)
with zipfile.ZipFile(out, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
print('packaged', out)
