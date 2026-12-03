// Copyright (c) 2022 NetEase, Inc. All rights reserved.
// Use of this source code is governed by a MIT license that can be
// found in the LICENSE file.

package com.netease.yunxin.kit.chatkit.ui.fun.view.message.viewholder;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import androidx.annotation.NonNull;
import com.netease.yunxin.kit.chatkit.ui.R;
import com.netease.yunxin.kit.chatkit.ui.common.MessageHelper;
import com.netease.yunxin.kit.chatkit.ui.common.TextLinkifyUtils;
import com.netease.yunxin.kit.chatkit.ui.custom.RichTextAttachment;
import com.netease.yunxin.kit.chatkit.ui.databinding.ChatBaseMessageViewHolderBinding;
import com.netease.yunxin.kit.chatkit.ui.databinding.FunChatMessageRichTextViewHolderBinding;
import com.netease.yunxin.kit.chatkit.ui.model.ChatMessageBean;
import com.netease.yunxin.kit.chatkit.ui.textSelectionHelper.SelectableTextHelper;

public class ChatRichTextMessageViewHolder extends FunChatBaseMessageViewHolder {
  /** 布局中标题在有正文时的底部留白，仅标题消息会临时改成与顶部一致 */
  private int titleBottomPaddingWithBody = -1;
  /** 布局里标题/正文的默认左右内边距，尾巴侧在此基础上额外叠加 */
  private int titleBaseStart = -1;

  private int titleBaseEnd = -1;
  private int contentBaseStart = -1;
  private int contentBaseEnd = -1;

  protected FunChatMessageRichTextViewHolderBinding viewBinding;

  public ChatRichTextMessageViewHolder(
      @NonNull ChatBaseMessageViewHolderBinding parent, int viewType) {
    super(parent, viewType);
  }

  @Override
  protected void addViewToMessageContainer() {
    viewBinding =
        FunChatMessageRichTextViewHolderBinding.inflate(
            LayoutInflater.from(parent.getContext()), getMessageContentContainer(), true);
  }

  /**
   * 左右间距对齐普通文本消息：fun 皮肤气泡背景的"尾巴"只在一侧 （自己发在右侧、收到的在左侧），文本消息会在尾巴侧额外留 4dp，富文本之前没有留，
   * 导致自己发右侧、收到左侧偏挤。这里按发送方向补齐。
   *
   * @param received true=收到的消息（尾巴在左）
   */
  private void applyTailSidePadding(boolean received) {
    int tail = viewBinding.getRoot().getResources().getDimensionPixelSize(R.dimen.dimen_2_dp);
    setHorizontalPadding(viewBinding.messageTitle, true, received, tail);
    setHorizontalPadding(viewBinding.messageContent, false, received, tail);
  }

  private void setHorizontalPadding(TextView view, boolean title, boolean received, int tail) {
    if (view == null) {
      return;
    }
    // 首次记录布局里的默认左右内边距，之后只在"尾巴侧"叠加，避免复用累积
    int baseStart = title ? titleBaseStart : contentBaseStart;
    int baseEnd = title ? titleBaseEnd : contentBaseEnd;
    if (baseStart < 0 || baseEnd < 0) {
      baseStart = view.getPaddingStart();
      baseEnd = view.getPaddingEnd();
      if (title) {
        titleBaseStart = baseStart;
        titleBaseEnd = baseEnd;
      } else {
        contentBaseStart = baseStart;
        contentBaseEnd = baseEnd;
      }
    }
    // 尾巴侧 +2dp、非尾巴侧 -2dp（自己发尾巴在右，收到尾巴在左）
    view.setPaddingRelative(
        received ? baseStart + tail : baseStart - tail,
        view.getPaddingTop(),
        received ? baseEnd - tail : baseEnd + tail,
        view.getPaddingBottom());
  }

  /**
   * 仅标题的换行消息：内容区为 GONE，标题底部留白需要补齐到与顶部一致，避免气泡上下间距不一致。
   *
   * @param titleOnly 是否只展示标题
   */
  private void applyTitleOnlyPadding(boolean titleOnly) {
    TextView title = viewBinding.messageTitle;
    if (titleBottomPaddingWithBody < 0) {
      titleBottomPaddingWithBody = title.getPaddingBottom();
    }
    title.setPaddingRelative(
        title.getPaddingStart(),
        title.getPaddingTop(),
        title.getPaddingEnd(),
        titleOnly ? title.getPaddingTop() : titleBottomPaddingWithBody);
  }

  @Override
  public void bindData(ChatMessageBean message, ChatMessageBean lastMessage) {
    super.bindData(message, lastMessage);
    if (message != null
        && message.getMessageData() != null
        && message.getMessageData().getAttachment() instanceof RichTextAttachment) {
      RichTextAttachment attachment = (RichTextAttachment) message.getMessageData().getAttachment();
      if (attachment != null) {
        applyTailSidePadding(MessageHelper.isReceivedMessage(message));
        applyTitleOnlyPadding(TextUtils.isEmpty(attachment.body));
        if (!TextUtils.isEmpty(message.getKeyword())) {
          MessageHelper.identifyFaceExpressionAndHighlight(
              viewBinding.getRoot().getContext(),
              viewBinding.messageTitle,
              attachment.title,
              message.getKeyword(),
              viewBinding
                  .getRoot()
                  .getContext()
                  .getResources()
                  .getColor(R.color.fun_chat_message_highlight_color));
          if (TextUtils.isEmpty(attachment.body)) {
            viewBinding.messageContent.setVisibility(View.GONE);
          } else {
            viewBinding.messageContent.setVisibility(View.VISIBLE);
            MessageHelper.identifyFaceExpressionAndHighlight(
                viewBinding.getRoot().getContext(),
                viewBinding.messageContent,
                attachment.body,
                message.getKeyword(),
                viewBinding
                    .getRoot()
                    .getContext()
                    .getResources()
                    .getColor(R.color.fun_chat_message_highlight_color));
          }
        } else {
          viewBinding.messageTitle.setText(attachment.title);
          if (TextUtils.isEmpty(attachment.body)) {
            viewBinding.messageContent.setVisibility(View.GONE);
          } else {
            viewBinding.messageContent.setVisibility(View.VISIBLE);
            MessageHelper.identifyExpression(
                viewBinding.getRoot().getContext(),
                viewBinding.messageContent,
                attachment.body,
                message.getMessageData().getMessage());
          }
          TextLinkifyUtils.addLinks(
              viewBinding.messageContent, itemClickListener, position, currentMessage, properties);
          TextLinkifyUtils.addLinks(
              viewBinding.messageTitle, itemClickListener, position, currentMessage, properties);
        }
        //    设置选中文本监听回调
        SelectableTextHelper.getInstance()
            .setSelectableOnChangeListener(
                (view, pos, msg, text, isSelectAll) -> {
                  if (itemClickListener != null) {
                    itemClickListener.onTextSelected(view, pos, msg, text.toString(), isSelectAll);
                  }
                });
        //    设置长按事件
        viewBinding.messageContent.setOnLongClickListener(
            v -> {
              if (isMultiSelect) {
                return true;
              }
              SelectableTextHelper.getInstance()
                  .showSelectView(
                      viewBinding.messageContent,
                      viewBinding.messageContent.getLayout(),
                      position,
                      message);
              return false;
            });

        viewBinding.messageTitle.setOnClickListener(
            v -> {
              if (!isMultiSelect) {
                if (itemClickListener != null) {
                  itemClickListener.onMessageClick(v, position, currentMessage);
                }
                SelectableTextHelper.getInstance().dismiss();
              } else {
                viewBinding.getRoot().setOnClickListener(this::clickSelect);
              }
            });

        viewBinding.messageContent.setOnClickListener(
            v -> {
              if (!isMultiSelect) {
                if (itemClickListener != null) {
                  itemClickListener.onMessageClick(v, position, currentMessage);
                }
                SelectableTextHelper.getInstance().dismiss();
              } else {
                viewBinding.getRoot().setOnClickListener(this::clickSelect);
              }
            });
      }
    }
  }
}
