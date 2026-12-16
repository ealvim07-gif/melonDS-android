package me.magnum.melonds.ui.emulator.input

import me.magnum.melonds.LocalPlayers
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.domain.model.Point

class MelonTouchHandler : IInputListener {
    private var isLidClosed = false

    override fun onKeyPress(key: Input) {
        if (key == Input.HINGE) {
            handleHingePress()
        } else {
            LocalPlayers.onInputDown(key)
        }
    }

    override fun onKeyReleased(key: Input) {
        if (key != Input.HINGE) {
            LocalPlayers.onInputUp(key)
        }
    }

    override fun onTouch(point: Point) {
        LocalPlayers.onScreenTouch(point.x, point.y)
    }

    private fun handleHingePress() {
        isLidClosed = !isLidClosed
        if (isLidClosed) {
            LocalPlayers.onInputDown(Input.HINGE)
        } else {
            LocalPlayers.onInputUp(Input.HINGE)
        }
    }
}