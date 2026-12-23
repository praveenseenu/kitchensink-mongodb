package com.kitchensink.insights;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensink.config.MongoConfig;
import com.kitchensink.insights.MongoInsights.IndexDetails;
import com.kitchensink.member.Member;
import com.kitchensink.member.MemberCollectionInitializer;
import com.kitchensink.member.MemberNumbers;
import com.kitchensink.support.MongoContainerConfig;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.ActiveProfiles;

@DataMongoTest
@ActiveProfiles("local")
@Import({MongoContainerConfig.class, MongoConfig.class, MemberCollectionInitializer.class, MemberNumbers.class,
        MongoInsights.class})
class MongoInsightsIT {

    @Autowired
    private MongoTemplate mongo;
    @Autowired
    private MemberCollectionInitializer initializer;
    @Autowired
    private MongoInsights insights;

    @BeforeEach
    void freshDatabase() {
        mongo.getDb().drop();
        initializer.run(null);
    }

    @Test
    void showsTheNewestMemberAsStored() {
        assertThat(insights.newestMember()).isNull();
        Member adam = new Member(new ObjectId("ffffffffffffffffffffffff"), 1, "Adam", "adam@x.com", "2125551234");
        mongo.insert(adam);
        mongo.insert(new Member(null, 2, "Jane", "jane@x.com", "2125551234"));

        assertThat(insights.newestMember().member()).isEqualTo(adam);
        assertThat(insights.newestMember().json()).contains("\"_id\": ObjectId", "\"number\": NumberLong", "\"name\": \"Adam\"");
    }

    @Test
    void showsIndexesAndValidationRules() {
        assertThat(insights.indexes())
                .contains(new IndexDetails("uk_members_email", "{\"email\": 1}", true))
                .extracting(IndexDetails::name).contains("_id_", "ix_members_name_id");
        assertThat(insights.validationRules()).contains("$jsonSchema", "\"maxLength\": 25");
    }

    @Test
    void planReportsWhatMongoReallyDoes() {
        for (int i = 1; i <= 5; i++) {
            mongo.insert(new Member(null, i, "Jane", "jane" + i + "@x.com", "2125551234"));
        }

        var indexed = insights.memberListPlan(2);
        assertThat(indexed.stages()).containsExactly("IXSCAN", "FETCH", "LIMIT");
        assertThat(indexed.index()).isEqualTo("ix_members_name_id");
        assertThat(indexed.sortsInMemory()).isFalse();
        assertThat(indexed.returned()).isEqualTo(2);
        assertThat(indexed.documentsExamined()).as("only the page is read").isEqualTo(2);

        mongo.indexOps(Member.COLLECTION).dropIndex("ix_members_name_id");
        assertThat(insights.memberListPlan(2).sortsInMemory()).isTrue();
    }
}
