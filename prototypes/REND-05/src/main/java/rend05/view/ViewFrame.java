package rend05.view;

import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;

/**
 * Where the viewer's native coordinates stand at one display time: the native point that stands for an
 * astronomical state. For a seated viewer, their own drawn craft and its state; for a floating one, their
 * region's anchor and origin.
 */
public record ViewFrame(Vec nativePoint, AstroState state) {}
