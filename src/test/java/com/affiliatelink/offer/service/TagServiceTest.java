package com.affiliatelink.offer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.affiliatelink.offer.entity.Tag;
import com.affiliatelink.offer.repository.TagRepository;

@ExtendWith(MockitoExtension.class)
class TagServiceTest {

    @Mock
    private TagRepository tagRepository;

    @InjectMocks
    private TagService tagService;

    @Test
    void shouldSaveTagWithLowercaseTrimmedName() {
        // Given
        when(tagRepository.findByName("tech")).thenReturn(Optional.empty());
        when(tagRepository.save(any(Tag.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // When
        Tag result = tagService.createOrFind("  TeCh  ");

        // Then
        ArgumentCaptor<Tag> savedTag = ArgumentCaptor.forClass(Tag.class);
        verify(tagRepository).save(savedTag.capture());
        assertThat(savedTag.getValue().getName()).isEqualTo("tech");
        assertThat(result).isSameAs(savedTag.getValue());
    }

    @Test
    void shouldReuseExistingTagInsteadOfSavingDuplicate() {
        // Given
        Tag existingTag = new Tag("tech");
        when(tagRepository.findByName("tech")).thenReturn(Optional.of(existingTag));

        // When
        Tag result = tagService.createOrFind(" TeCh ");

        // Then
        assertThat(result).isSameAs(existingTag);
        verify(tagRepository, never()).save(any(Tag.class));
    }
}
