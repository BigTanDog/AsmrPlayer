import glob,re
tot=fail=err=skip=0
for f in glob.glob('app/build/test-results/testDebugUnitTest/*.xml'):
    h=open(f,encoding='utf-8').read(600)
    m=re.search(r'<testsuite[^>]*>',h)
    if not m: continue
    tag=m.group(0)
    def g(k):
        mm=re.search(k+r'="(\d+)"',tag)
        return int(mm.group(1)) if mm else 0
    tot+=g('tests'); fail+=g('failures'); err+=g('errors'); skip+=g('skipped')
print('tests',tot,'failures',fail,'errors',err,'skipped',skip)
