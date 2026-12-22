package spacemod.events;
import spacemod.frames.AstroState;
public record SubjectState(AstroState state, boolean accuracyGuaranteed, long revision) {}
