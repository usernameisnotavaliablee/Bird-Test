#!/usr/bin/env python3
"""Regression tests for the attribute-order-independent manifest patch."""

import os
import tempfile
import unittest

import patch_manifest


MANIFEST = """<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:name="com.nesun.stub.ZAP">
        <activity android:name="com.kingosoft.activity_kb_common.LogoImageActivity">
            <intent-filter>
                <action android:name="android.intent.action.MAIN"/>
            </intent-filter>
        </activity>
        <activity android:exported="false" android:name="qc.other.ExistingActivity"/>
        <provider android:authorities="com.kingosoft.activity_kb_common.qxdump" android:exported="false" android:name="qx.Boot"/>
        <provider android:name="qx.BootDump" android:authorities="com.kingosoft.activity_kb_common.qxdump">
            <meta-data android:name="old" android:value="1"/>
        </provider>
    </application>
</manifest>
"""


class ManifestPatchTest(unittest.TestCase):
    def patch(self, path):
        args = [
            "patch_manifest.py",
            path,
            "qx.Boot",
            "--flatten",
            "--probe",
            "--offline-timetable",
        ]
        self.assertEqual(patch_manifest.main(args), 0)

    def check(self, path):
        args = [
            "patch_manifest.py",
            path,
            "qx.Boot",
            "--flatten",
            "--probe",
            "--offline-timetable",
            "--check",
        ]
        self.assertEqual(patch_manifest.main(args), 0)

    def test_sorted_attributes_and_idempotence(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "AndroidManifest.xml")
            with open(path, "w", encoding="utf-8") as stream:
                stream.write(MANIFEST)

            self.patch(path)
            self.patch(path)
            self.check(path)

            with open(path, encoding="utf-8") as stream:
                text = stream.read()
            self.assertEqual(text.count('android:name="qx.Boot"'), 1)
            self.assertEqual(text.count('android:name="qx.BootDump"'), 0)
            self.assertEqual(text.count('android:name="qx.ProbeActivity"'), 1)
            self.assertEqual(text.count('android:name="qx.OfflineTimetableActivity"'), 1)
            self.assertEqual(text.count('android:name="android.app.shortcuts"'), 1)
            self.assertNotIn("com.nesun.stub.ZAP", text)
            self.assertIn('android:name="qc.other.ExistingActivity"', text)


if __name__ == "__main__":
    unittest.main()
