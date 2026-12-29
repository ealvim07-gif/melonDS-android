            Overlay.WHEEL -> LabWheel(hideControls,SettingsRepo.fastForward) { action ->
                overlay = when(action) {
                    0 -> Overlay.STATE_SAVE
                    1 -> Overlay.STATE_LOAD
                    4 -> Overlay.MENU
                    7 -> Overlay.SETTINGS
                    else -> Overlay.NONE
                }
                when(action) {
                    2 -> dispatchExtra(4,false)
                    3 -> toggleControls()
                    5 -> blow=true
                    6 -> lab?.toggleSpeed()
                    else -> Unit
                }
            }
