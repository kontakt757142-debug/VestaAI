package com.vesta.ai;
public class DialogueTest {
 public static void main(String[] args){
  var c=new OfflineVestaAdvisor.Context(800.0,90.0,null,0,0);
  var missing=new OfflineVestaAdvisor.Context(null,null,null,0,0);
  assert DialogueMemory.directFact("Сколько оборотов?",c).contains("800");
  assert DialogueMemory.directFact("Обороты",missing).contains("нет");
  assert DialogueMemory.directFact("Почему плавают обороты?",c)==null;
  assert DialogueMemory.directFact("Горит красная лампа давления масла",c).contains("заглуши");
  assert DialogueMemory.serviceQuestion("Покажи историю обслуживания");
  assert DialogueMemory.casual("Спасибо!")!=null;
  var m=new DialogueMemory(); for(int i=0;i<4;i++)m.add("question"+i,"answer"+i);
  assert !m.context().contains("question0") && m.lastQuestion().equals("question3");
  assert DialogueMemory.redact("XTAGFK12012345678").contains("скрыт");
  m.clear();assert m.context().isEmpty();
  System.out.println("PASS 9 dialogue assertions");
 }
}
