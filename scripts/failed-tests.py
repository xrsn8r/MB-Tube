"""Lists the tests that failed as Class#test,Class#test. Stops with an error if the run didn't get to every test."""
import glob, sys, xml.etree.ElementTree as xml

files = glob.glob(sys.argv[1] + "/**/TEST-*.xml", recursive=True)
if not files: sys.exit("No results")
failed = []
for file in files:
    suite = xml.parse(file).getroot()
    for case in suite.iter("testcase"):
        for bad in [*case.iter("failure"), *case.iter("error")]:
            if "crashed" in (bad.text or "") or "failed to complete" in (bad.text or ""): sys.exit("Stopped halfway")
            failed.append(case.get("classname") + "#" + case.get("name"))
print(",".join(dict.fromkeys(failed)))
