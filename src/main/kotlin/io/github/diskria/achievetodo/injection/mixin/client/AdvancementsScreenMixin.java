//    @WrapOperation(
//        method = "init",
//        at = @At(
//            value = "INVOKE",
//            target = "Ljava/util/Map;values()Ljava/util/Collection;"
//        )
//    )
//    public Collection<AdvancementTab> setAbilitiesTabOpenedByDefault(
//        Map<AdvancementEntry, AdvancementTab> tabs,
//        @NotNull Operation<Collection<AdvancementTab>> original
//    ) {
//        return original.call(tabs).stream().filter(tab ->
//            AdvancementsTabType.findByAdvancement(tab.getRoot()) == AdvancementsTabType.ABILITIES
//        ).toList();
//    }
