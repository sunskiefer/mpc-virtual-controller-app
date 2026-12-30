#!/usr/bin/env python3
"""Rewrites the few lambdas in JSch as plain classes (this build has no lambda converter).  jsch_for_android.py <folder com/jcraft/jsch>"""
import glob, os, re, sys
R = "new Runnable() { public void run() { %s.run(); } }"
for f in glob.glob(sys.argv[1] + "/**/*.java", recursive=True):
    s = o = open(f, encoding="utf-8").read(); c = os.path.basename(f)[:-5]
    s = s.replace("Thread::new", "new ThreadFactory() { public Thread newThread(Runnable r) { return new Thread(r); } }")
    s = re.sub(r"\bthis::run\b", R % (c + ".this"), s)
    s = s.replace("newThread(pw::run)", "newThread(" + R % "pw" + ")")
    if "channel::run" in s:
        s = s.replace("channel::run", "runs(channel)")
        s = s[:s.rindex("}")] + "  private static Runnable runs(final Channel c) { return new Runnable() { public void run() { c.run(); } }; }\n}\n"
    s = re.sub(r"\(\) -> (.*?)\);", lambda m: "new java.util.function.Supplier<String>() { public String get() { return %s; } });" % m.group(1).replace("this.", c + ".this."), s)
    if c == "OpenSSHConfig":
        names = '"KEXALGORITHMS", "CIPHERS", "HOSTKEYALGORITHMS", "MACS", "PUBKEYACCEPTEDALGORITHMS", "PUBKEYACCEPTEDKEYTYPES"'
        s = re.sub(r"= Stream\s*\.of\(.*?toSet\(\)\);", "= new java.util.HashSet<>(java.util.Arrays.asList(%s));" % names, s, flags=re.S)
    if s != o: open(f, "w", encoding="utf-8").write(s); print("changed", c)
