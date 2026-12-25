package hudson.plugins.summary_report.report;

import java.util.ArrayList;

/**
 * Class responsible for creating a Bootstrap card.
 */
public class Card {

    private String status;
    private String title;
    private ArrayList<Object> objectList;

    /**
     * Constructor.
     */
    public Card() {
        objectList = new ArrayList<>();
        status = "card";
    }

    /**
     * Get the status.
     * @return the status
     */
    public String getStatus() {
        return status;
    }

    /**
     * Get the card title.
     * @return the title
     */
    public String getTitle() {
        return title;
    }

    /**
     * Set the card title.
     * @param title the title to set
     */
    public void setTitle(final String title) {
        this.title = title;
    }

    /**
     * Get the current object list.
     * @return the objectList
     */
    public ArrayList<Object> getObjectList() {
        return objectList;
    }

    /**
     * Set the current object list.
     * @param objectList the objectList to set
     */
    public void setObjectList(final ArrayList<Object> objectList) {
        this.objectList = objectList;
    }

    /**
     * Add an object to the current object list.
     * @param object the object to add
     */
    public void addObject(final Object object) {
        this.objectList.add(object);
    }
}
