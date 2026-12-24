import glob, xml.etree.ElementTree as E
for f in glob.glob("baselineprofile/build/outputs/androidTest-results/connected/**/*.xml", recursive=True):
    for case in E.parse(f).iter("testcase"):
        for kind in ("failure", "error"):
            for x in case.iter(kind):
                print("==", case.get("classname").split(".")[-1], case.get("name"))
                print("\n".join((x.text or x.get("message") or "").splitlines()[:14]))
