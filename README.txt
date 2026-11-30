MUTE BUTTON - build it on GitHub (no Android Studio needed)
============================================================

1. Create a free account at github.com and click  New repository.
   Name it  mute-button  and choose PUBLIC (so you can download the APK on your tablet
   without logging in).  Click Create repository.
2. Unzip this file on your computer. Open the unzipped MuteButton folder.
3. On the new repository page click  "uploading an existing file".
   Select EVERYTHING inside the folder (including the hidden-looking .github folder)
   and drag it into the browser. Wait for the upload, then click  Commit changes.
4. Click the  Actions  tab. A run called "Build APK" starts automatically (about 5 minutes).
   If it does not, open "Build APK" > Run workflow.
5. When the run has a green tick, go back to the repository front page and click
   Releases (right side). Open the latest build and download  MuteButton.apk.
   (Or open the run and download "MuteButton-apk" under Artifacts, which is a zip.)
6. First uninstall the old Mute Button from the tablet, then install the new APK.

If the run shows a red cross, open it, copy the error text and send it to Claude.
