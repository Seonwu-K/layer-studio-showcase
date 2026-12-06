package com.layerstudio.backend.quest.domain;

import com.layerstudio.backend.global.common.BaseTimeEntity;
import com.layerstudio.backend.user.domain.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Entity
@Table(name = "quest_templates")
public class QuestTemplate extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;

    @Enumerated(EnumType.STRING)
    @Column(name = "difficulty", nullable = false, length = 30)
    private QuestDifficulty difficulty;

    @Column(name = "category", nullable = false, length = 30)
    private String category;

    @Column(name = "reward_exp", nullable = false)
    private int rewardExp;

    @Column(name = "reward_point", nullable = false)
    private int rewardPoint;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @OneToMany(mappedBy = "questTemplate", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<QuestTemplateTag> tags = new ArrayList<>();

    @OneToMany(mappedBy = "questTemplate", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<QuestTemplateImage> images = new ArrayList<>();

    protected QuestTemplate() {
    }

    public QuestTemplate(
            String title,
            String description,
            boolean isActive,
            QuestDifficulty difficulty,
            String category,
            int rewardExp,
            int rewardPoint,
            User createdBy
    ) {
        this.title = title;
        this.description = description;
        this.isActive = isActive;
        this.difficulty = difficulty;
        this.category = category;
        this.rewardExp = rewardExp;
        this.rewardPoint = rewardPoint;
        this.createdBy = createdBy;
    }

    public void replaceTags(List<String> tagNames) {
        tags.clear();

        for (String tagName : tagNames) {
            tags.add(new QuestTemplateTag(this, tagName));
        }
    }

    public void replaceImages(List<String> imageUrls) {
        images.clear();

        for (int index = 0; index < imageUrls.size(); index++) {
            images.add(new QuestTemplateImage(this, imageUrls.get(index), index));
        }
    }

    public void update(
            String title,
            String description,
            boolean isActive,
            QuestDifficulty difficulty,
            String category,
            int rewardExp,
            int rewardPoint
    ) {
        this.title = title;
        this.description = description;
        this.isActive = isActive;
        this.difficulty = difficulty;
        this.category = category;
        this.rewardExp = rewardExp;
        this.rewardPoint = rewardPoint;
    }

    public void deactivate() {
        isActive = false;
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public boolean isActive() {
        return isActive;
    }

    public QuestDifficulty getDifficulty() {
        return difficulty;
    }

    public String getCategory() {
        return category;
    }

    public int getRewardExp() {
        return rewardExp;
    }

    public int getRewardPoint() {
        return rewardPoint;
    }

    public QuestReward reward() {
        return new QuestReward(rewardExp, rewardPoint);
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public List<String> getTagNames() {
        return tags.stream()
                .map(QuestTemplateTag::getTagName)
                .toList();
    }

    public List<String> getImageUrls() {
        return images.stream()
                .sorted(Comparator.comparingInt(QuestTemplateImage::getSortOrder))
                .map(QuestTemplateImage::getImageUrl)
                .toList();
    }
}
