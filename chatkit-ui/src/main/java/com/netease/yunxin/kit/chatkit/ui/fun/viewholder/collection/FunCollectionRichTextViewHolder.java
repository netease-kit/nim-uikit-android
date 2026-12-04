// Copyright (c) 2022 NetEase, Inc. All rights reserved.
// Use of this source code is governed by a MIT license that can be
// found in the LICENSE file.

package com.netease.yunxin.kit.chatkit.ui.fun.viewholder.collection;

import android.text.style.ImageSpan;
import android.view.LayoutInflater;
import android.view.View;
import androidx.annotation.NonNull;
import com.netease.yunxin.kit.chatkit.ui.common.MessageHelper;
import com.netease.yunxin.kit.chatkit.ui.common.TextLinkifyUtils;
import com.netease.yunxin.kit.chatkit.ui.custom.RichTextAttachment;
import com.netease.yunxin.kit.chatkit.ui.databinding.FunCollectionBaseViewHolderBinding;
import com.netease.yunxin.kit.chatkit.ui.databinding.FunCollectionRichTextViewHolderBinding;
import com.netease.yunxin.kit.chatkit.ui.interfaces.IMessageItemClickListener;
import com.netease.yunxin.kit.chatkit.ui.model.ChatMessageBean;
import com.netease.yunxin.kit.chatkit.ui.model.CollectionBean;
import com.netease.yunxin.kit.chatkit.ui.textSelectionHelper.TextLayoutUtils;

/** 收藏消息富文本消息view holder */
public class FunCollectionRichTextViewHolder extends FunCollectionBaseViewHolder {

  protected FunCollectionRichTextViewHolderBinding viewBinding;

  public FunCollectionRichTextViewHolder(
      @NonNull FunCollectionBaseViewHolderBinding parent, int viewType) {
    super(parent, viewType);
  }

  @Override
  public void addContainer() {
    viewBinding =
        FunCollectionRichTextViewHolderBinding.inflate(
            LayoutInflater.from(parent.getContext()), getContainer(), true);
  }

  @Override
  public void onBindData(CollectionBean message, int position) {
    super.onBindData(message, position);
    if (message != null
        && message.getMessageData() != null
        && message.getCustomAttachment() instanceof RichTextAttachment) {
      RichTextAttachment attachment = (RichTextAttachment) message.getCustomAttachment();
      if (attachment != null) {
        viewBinding.messageTitle.setText(attachment.title);
        MessageHelper.identifyFaceExpression(
            viewBinding.getRoot().getContext(),
            viewBinding.messageContent,
            attachment.body,
            ImageSpan.ALIGN_BOTTOM);
        // 指定模式（例如只识别电话和邮箱）
        TextLinkifyUtils.addLinks(
            viewBinding.messageTitle,
            new IMessageItemClickListener() {
              @Override
              public boolean onMessageClickableSpanClick(
                  View view, int position, ChatMessageBean messageInfo, String target) {
                itemListener.onMessageClickableSpanClick(view, position, messageInfo, target);
                return true;
              }
            },
            position,
            null);

        // 指定模式（例如只识别电话和邮箱）
        TextLinkifyUtils.addLinks(
            viewBinding.messageContent,
            new IMessageItemClickListener() {
              @Override
              public boolean onMessageClickableSpanClick(
                  View view, int position, ChatMessageBean messageInfo, String target) {
                itemListener.onMessageClickableSpanClick(view, position, messageInfo, target);
                return true;
              }
            },
            position,
            null);
        // 富文本内容与文本消息保持一致：最多 3 行，超出补省略号
        TextLayoutUtils.limitLinesWithEllipsis(viewBinding.messageContent, 2);
        viewBinding.messageContent.setOnClickListener(
            v -> itemListener.onMessageClick(v, position, message));
        viewBinding.messageTitle.setOnClickListener(
            v -> itemListener.onMessageClick(v, position, message));
      }
    }
  }
}
