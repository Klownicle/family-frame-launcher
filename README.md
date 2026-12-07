# Family Frame Launcher

> **Personal AI-created project — no warranty or support.** Project-specific code and
> documentation were created entirely with AI for the owner's personal use. Free to use
> under the [MIT License](LICENSE). Software and instructions are provided **as is**;
> correctness, completeness, functionality, compatibility and security are not guaranteed.
> There is no obligation to provide assistance, maintenance, fixes or updates. Use at your
> own risk; warranty and liability limitations apply to the extent permitted by law.
> Read [the full usage and support disclaimer](DISCLAIMER.md). Third-party rights remain unchanged.

A dark, native Android Home chooser for the Akimart/Frameo pilot. It defaults to Family Frame
after ten visible seconds and keeps the original Frameo app available as a manual fallback.
Current release: **0.5.0 / version code 5**. Package: `com.klownicle.framechooser`.

* [Installation, rollback and behavior](docs/installation.md)
* [Building, signing and maintaining releases](docs/development.md)
* [Complete hardware/update-protection guide](https://github.com/klownicle/family-frame-setup)
* [Validation and limits](docs/validation.md)

The chooser is an Android Home application, not a firmware bootloader or recovery environment.
It requests no Android permissions and does not itself download/install apps or change default Home.
Frameo network controls depend on existing root and the exact pinned Rethink integration described
in the setup guide. The red stock Frameo boot splash remains unchanged.


## Screenshots

Actual launcher 0.5.0 on the pilot frame, with auto-start paused.

![Dark launcher with Family Frame and Frameo fallback](docs/images/launcher.png)
