<script setup lang="ts">
import mediaCenterLogo from '../assets/media-center-logo.png'
import qinglanImagingLogo from '../assets/qinglan-imaging-logo.png'
</script>

<template>
  <div class="brand-logos">
    <img class="brand-primary" :src="mediaCenterLogo" alt="传媒中心标识" />
    <img :src="qinglanImagingLogo" alt="青蓝影像" />
  </div>
</template>
