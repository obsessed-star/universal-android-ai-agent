package com.universal.agent
import com.universal.agent.core.GroceryList
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class GroceryListTest {
    @Test fun routesAddingAndViewingRatherThanPurchasing(){
        val add=mapOf("Alışveriş listeme süt ve ekmek ekle" to listOf("süt","ekmek"),
            "Market listeme: beyaz peynir, 2 elma" to listOf("beyaz peynir","2 elma"),
            "Alışveriş listesine: çay; pirinç" to listOf("çay","pirinç"),
            "Market listesini yap: Yumurta" to listOf("Yumurta"))
        for((q,names) in add)assertEquals(q,GroceryList.Request.Add(names),GroceryList.parse(q))
        val show=listOf("Alışveriş listemi göster","Market listemi aç","Marketten ne alacağım?","Alışveriş listemde ne var?")
        for(q in show)assertEquals(q,GroceryList.Request.Open,GroceryList.parse(q))
        for(q in add.keys+show)assertEquals(q,TaskRouting.Route.GROCERY_LIST,TaskRouting.choose(q,true,true,true,true))
        assertNull(GroceryList.parse("Alışveriş listeme süt ekle sonra sipariş ver"))
        assertNull(GroceryList.parse("Market listeme: ekmek sonra listeyi sil"))
    }
    @Test fun preservesCheckedItemsAndAvoidsDuplicateProducts(){
        val old=listOf(GroceryList.Item("Süt",true))
        assertEquals(old+GroceryList.Item("Ekmek"),GroceryList.merge(old,listOf("sut","Ekmek","EKMEK")))
        assertNull(GroceryList.merge(List(60){GroceryList.Item("Ürün "+it)},listOf("başka")))
    }
}