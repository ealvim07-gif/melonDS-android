    val lab = toolsLab
    var blow by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(blow) {
        if (blow) {
            try {
                SeedlessCore.whitenoise(true)
                kotlinx.coroutines.delay(1200)
            } finally {
                SeedlessCore.whitenoise(false)
                blow=false
            }
        }
    }
    androidx.compose.runtime.DisposableEffect(lab,overlay,editingControls,loading) {
        if (lab != null && !MultiplayerSession.active && !loading && !editingControls && overlay == Overlay.NONE) {
            lab.showTools({ overlay=Overlay.WHEEL },{ overlay=Overlay.SETTINGS })
        }
        onDispose { lab?.hideTools() }
    }
    BackHandler(enabled = overlay == Overlay.WHEEL) { overlay=Overlay.NONE }
