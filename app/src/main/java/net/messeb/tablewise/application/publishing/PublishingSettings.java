package net.messeb.tablewise.application.publishing;

/** @param batchSize maximum number of events per landing file */
public record PublishingSettings(int batchSize) {}
