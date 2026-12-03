// Copyright (c) 2022 NetEase, Inc. All rights reserved.
// Use of this source code is governed by a MIT license that can be
// found in the LICENSE file.

package com.netease.yunxin.kit.chatkit.ui.fun.view.message.viewholder;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import com.bumptech.glide.Glide;
import com.netease.nimlib.sdk.v2.message.attachment.V2NIMMessageLocationAttachment;
import com.netease.yunxin.kit.alog.ALog;
import com.netease.yunxin.kit.chatkit.ui.ChatKitClient;
import com.netease.yunxin.kit.chatkit.ui.ChatKitUIConstant;
import com.netease.yunxin.kit.chatkit.ui.R;
import com.netease.yunxin.kit.chatkit.ui.common.MessageHelper;
import com.netease.yunxin.kit.chatkit.ui.databinding.ChatBaseMessageViewHolderBinding;
import com.netease.yunxin.kit.chatkit.ui.databinding.FunChatMessageLocationViewHolderBinding;
import com.netease.yunxin.kit.chatkit.ui.model.ChatMessageBean;

public class ChatLocationMessageViewHolder extends FunChatBaseMessageViewHolder {
  public static final String TAG = "ChatLocationMessageViewHolder";
  FunChatMessageLocationViewHolderBinding binding;
  V2NIMMessageLocationAttachment attachment;

  public ChatLocationMessageViewHolder(
      @NonNull ChatBaseMessageViewHolderBinding parent, int viewType) {
    super(parent, viewType);
  }

  @Override
  protected int getMessageReactionGroupTopInsetPx() {
    return parent.getResources().getDimensionPixelSize(R.dimen.dimen_12_dp);
  }

  @Override
  protected void onLayoutConfig(ChatMessageBean messageBean) {
    super.onLayoutConfig(messageBean);
    ViewGroup.MarginLayoutParams rootParams =
        (ViewGroup.MarginLayoutParams) binding.getRoot().getLayoutParams();
    int inset = parent.getResources().getDimensionPixelSize(R.dimen.dimen_8_dp);
    boolean isReceivedMessage = MessageHelper.isReceivedMessage(messageBean) || !isChatMsg();
    rootParams.setMarginStart(isReceivedMessage ? inset : 0);
    rootParams.setMarginEnd(isReceivedMessage ? 0 : inset);
    binding.getRoot().setLayoutParams(rootParams);
  }

  @Override
  public void addViewToMessageContainer() {
    binding =
        FunChatMessageLocationViewHolderBinding.inflate(
            LayoutInflater.from(parent.getContext()), getMessageContentContainer(), true);
  }

  @Override
  public void bindData(ChatMessageBean message, ChatMessageBean lastMessage) {
    ALog.d(
        ChatKitUIConstant.LIB_TAG,
        TAG,
        "bindData" + "title" + message.getMessageData().getMessage().getText());
    super.bindData(message, lastMessage);
    attachment =
        (V2NIMMessageLocationAttachment) message.getMessageData().getMessage().getAttachment();
    if (attachment == null) {
      return;
    }
    if (!TextUtils.isEmpty(currentMessage.keyword)) {
      MessageHelper.identifyHighlight(
          parent.getContext(),
          binding.locationItemTitle,
          message.getMessageData().getText(),
          currentMessage.getKeyword(),
          ContextCompat.getColor(parent.getContext(), R.color.fun_chat_message_highlight_color));
      MessageHelper.identifyHighlight(
          parent.getContext(),
          binding.locationItemAddress,
          attachment.getAddress(),
          currentMessage.getKeyword(),
          ContextCompat.getColor(parent.getContext(), R.color.fun_chat_message_highlight_color));
    } else {
      binding.locationItemTitle.setText(message.getMessageData().getText());
      binding.locationItemAddress.setText(attachment.getAddress());
    }
    // 标题/地址有一个为空时隐藏，由容器 gravity=center_vertical 保证剩下一行居中
    binding.locationItemTitle.setVisibility(
        TextUtils.isEmpty(message.getMessageData().getMessage().getText())
            ? View.GONE
            : View.VISIBLE);
    binding.locationItemAddress.setVisibility(
        TextUtils.isEmpty(attachment.getAddress()) ? View.GONE : View.VISIBLE);
    if (itemClickListener != null) {
      binding.locationClick.setOnClickListener(
          v -> itemClickListener.onMessageClick(v, position, currentMessage));
    }

    String path = null;
    if (ChatKitClient.getMessageMapProvider() != null) {
      path =
          ChatKitClient.getMessageMapProvider()
              .getChatMpaItemImage(attachment.getLatitude(), attachment.getLongitude());
      if (!TextUtils.isEmpty(path) && binding.locationItemMapView.getContext() != null) {
        binding.locationMapMarkerIv.setVisibility(View.VISIBLE);
        Glide.with(binding.locationItemMapView.getContext())
            .load(path)
            .into(binding.locationItemMapIv)
            .onLoadFailed(
                parent
                    .getContext()
                    .getResources()
                    .getDrawable(R.drawable.ic_chat_location_default));
      }
    }
    if (TextUtils.isEmpty(path)) {
      binding.locationItemMapIv.setImageResource(R.drawable.ic_chat_location_default);
      binding.locationMapMarkerIv.setVisibility(View.GONE);
    }
  }

  @Override
  protected boolean useForwardMessageBackground(ChatMessageBean messageBean) {
    return true;
  }
}
