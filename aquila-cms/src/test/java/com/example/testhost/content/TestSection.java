package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsRecordBase;
import dev.aquilacms.cms.content.RecordModel;

/**
 * What {@link TestPost}'s sections have in common: a list of these is mixed, and holds any of the subclasses. They are
 * found because they are in the application's packages; nothing lists them.
 */
@CmsRecordBase(suffix = "Section")
public abstract class TestSection extends RecordModel {
}
